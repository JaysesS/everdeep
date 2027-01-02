package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Builder;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.GolemCombat;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.PermanentRewards;
import dev.jayse.everdeep.siege.PermanentRewards.Reward;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.Research;
import dev.jayse.everdeep.siege.Research.Technology;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Weapon;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import dev.jayse.everdeep.siege.WaveRewards.Bonus;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.border.BorderChangeListener;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.IOUtilities;

public final class SiegeData extends SavedData {
    static final int FORMAT = 31;
    private static final String ADMISSION_RESET = "everdeep_admission_reset";
    private static final String OBSERVED = "everdeep_observed_battle";
    private static final String OBSERVED_DEFEATS = "everdeep_observed_defeats";
    private static final String REVIVED = "everdeep_revived_after_battle";
    private static final String ROLLBACK = "everdeep_recovered_after_rollback";
    private static final String REVIVAL_SEQUENCE = "everdeep_revival_sequence";
    private static final String OBSERVER_LOSS = "everdeep_settled_observer_loss";
    private static final String LOSS_BATTLE = "everdeep_settled_loss_battle";
    private static final String REVIVED_HEALTH = "everdeep_health_after_revival";
    private static final String HEARTS_SIEGE = "everdeep_hearts_siege";
    private static final String HEARTS_ADMISSION = "everdeep_hearts_admission";
    private static final String INVENTORY_AT_GRANT = "everdeep_inventory_at_heart_grant";
    private static final String CREDITED_HEARTS = "everdeep_removed_hearts";
    private static final String RETURNED = "everdeep_returned_after_defeat";
    private static final String RETURN_PENDING = "everdeep_pending_after_defeat";
    private static final String INVENTORY_LOSS = "everdeep_inventory_loss";
    private static final String INVENTORY_AT_FALL = "everdeep_inventory_at_fall";
    private boolean awaitingEnemies;
    private long notifiedLoss = Siege.NO_BATTLE;
    private final Set<UUID> deathsDuringRecount = new HashSet<>();
    private final Set<UUID> discardingInventory = new HashSet<>();
    private final Siege siege;
    private WaveRewards recordedRewards;
    private PermanentRewards recordedPermanent;
    private Research recordedResearch;
    private long recordedDefeat;
    private Participant.BossReport recordedBoss;
    private final Function<List<Entity>, List<WaveRecovery.Live>> liveEnemies;
    private CompoundTag unsupported;
    private SiegeWalls walls;
    final MissingEnemies missing = new MissingEnemies();
    final BattleEntities<Entity> battleEntities = new BattleEntities<>(entity -> {
        if (!entity.isRemoved()) entity.discard();
    });
    final SiegePause pause = new SiegePause();
    final WaitingMode waitingMode = new WaitingMode(this);
    final CoreStorage storage = new CoreStorage();
    final CoreRepairs repairs = new CoreRepairs();
    final Map<UUID, MiningGate.Request> gateRequests = new HashMap<>();
    final Map<UUID, HandDrilling> drills = new HashMap<>();
    final MiningSpeed mining = new MiningSpeed();
    BorderChangeListener miningBorder;
    boolean areaLoaded;

    SiegeData(Wave.Planner planner) {
        this(new Siege(planner));
    }

    SiegeData(Siege siege) {
        this(siege, WaveRecovery::living);
    }

    SiegeData(Siege siege, Function<List<Entity>, List<WaveRecovery.Live>> liveEnemies) {
        this.siege = siege;
        this.liveEnemies = liveEnemies;
    }

    public static SiegeData get(MinecraftServer server) {
        var level = server.overworld();
        var planner = new Wave.Planner(level.random::nextInt, column -> WaveAttack.surface(level, column),
                (x, z) -> WaveAttack.loaded(level, x, z), column -> WaveAttack.lavaSurface(level, column),
                level.random::nextInt);
        var factory = new Factory<>(() -> new SiegeData(planner),
                (tag, registries) -> load(tag, planner, level.getGameTime()));
        return level.getDataStorage().computeIfAbsent(factory, "everdeep_siege");
    }

    SiegeWalls walls(ServerLevel overworld) {
        return walls(() -> new SiegeWalls(overworld, new WallBlocks.Loaded(overworld, siege), () -> overworld.players().stream()
                .map(player -> new SiegeWalls.Viewer(player.position(), player.connection::send)).toList()));
    }

    SiegeWalls walls(Supplier<SiegeWalls> create) {
        if (walls == null) walls = create.get();
        return walls;
    }

    boolean enemyDied(long battle, UUID id, Wave.Rank legacyRank, List<Participant> online) {
        if (!readable()) return false;
        // A boss report can checkpoint the world inside enemyDied, before the next chunk loads.
        boolean recorded = awaitingEnemies() && deathsDuringRecount.add(id);
        if (!siege.enemyDied(battle, id, legacyRank, online)) {
            if (recorded) deathsDuringRecount.remove(id);
            return false;
        }
        missing.forget(id);
        setDirty();
        return true;
    }

    Siege.Outcome finishBattle(long battle, List<Participant> online, Consumer<Cell> removeCore,
                               BiConsumer<Cell, BaseAssets> loseBase) {
        return finishBattle(battle, online, removeCore, loseBase, true);
    }

    Siege.Outcome finishBattle(long battle, List<Participant> online, Consumer<Cell> removeCore,
                               BiConsumer<Cell, BaseAssets> loseBase, boolean baseReady) {
        if (!baseReady) {
            if (battle == siege.battleId() && battle != notifiedLoss) {
                siege.view().filter(Siege.View::defeatPending).ifPresent(view -> {
                    notifiedLoss = battle;
                    online.forEach(member -> member.send(view, false));
                });
            }
            return Siege.Outcome.UNDECIDED;
        }
        // A builder may have placed the last span on the very tick the core fell.
        var assets = siege.view().map(Siege.View::assets).orElse(BaseAssets.EMPTY);
        var outcome = siege.finishBattle(battle, online, removeCore, center -> loseBase.accept(center, assets));
        if (outcome != Siege.Outcome.UNDECIDED) {
            deathsDuringRecount.clear();
            if (walls != null) walls.clear();
            missing.clear();
            setDirty();
            battleEntities.removeExpired(siege);
        }
        return outcome;
    }

    public void checkpoint(MinecraftServer server) {
        setDirty();
        server.overworld().getDataStorage().save();
        IOUtilities.waitUntilIOWorkerComplete();
    }

    void beforeRewardNotice(Participant.Notice notice, Runnable checkpoint) {
        if (notice.research()) {
            var current = siege.research();
            if (!current.open() && notice.event() == Participant.Event.RESEARCH) return;
            if (recordedResearch == null || current.revision() != recordedResearch.revision()
                    || !current.votes().equals(recordedResearch.votes())) {
                checkpoint.run();
                recordedResearch = current;
            }
            return;
        }
        if (notice.view().stage() == Siege.Stage.DEFEAT) {
            var current = siege.permanent();
            if (recordedPermanent == null || recordedDefeat != siege.battleId()
                    || !current.votes().equals(recordedPermanent.votes())
                    || !current.granted().equals(recordedPermanent.granted())) {
                checkpoint.run();
                recordedPermanent = current;
                recordedDefeat = siege.battleId();
            }
            return;
        }
        if (notice.boss() != null) {
            if (recordedBoss == notice.boss()) return;
            checkpoint.run();
            recordedBoss = notice.boss();
            return;
        }
        if (!notice.paused() && (notice.rewardResult() || notice.view().stage() == Siege.Stage.REWARD)) {
            recordRewards(notice.view().rewards(), checkpoint);
        }
    }

    public void checkpointRewards(MinecraftServer server) {
        recordRewards(siege.view().orElseThrow().rewards(), () -> checkpoint(server));
    }

    private void recordRewards(WaveRewards rewards, Runnable checkpoint) {
        // All recipients and countdown updates share one immutable ballot until a vote changes.
        if (recordedRewards == rewards) return;
        checkpoint.run();
        recordedRewards = rewards;
    }

    public Siege siege() {
        if (unsupported != null) throw new IllegalStateException("Unsupported Everdeep save");
        return siege;
    }

    public boolean readable() {
        return unsupported == null;
    }

    public static Cell cell(BlockPos pos) {
        return new Cell(pos.getX(), pos.getY(), pos.getZ());
    }

    public static BlockPos pos(Cell cell) {
        return new BlockPos(cell.x(), cell.y(), cell.z());
    }

    static SiegeData load(CompoundTag tag, Wave.Planner planner) {
        return load(tag, planner, Long.MAX_VALUE);
    }

    static SiegeData load(CompoundTag tag, Wave.Planner planner, long worldTime) {
        int format = tag.getInt("format");
        if (format < 1 || format > FORMAT) {
            var data = new SiegeData(planner);
            data.unsupported = tag.copy();
            return data;
        }
        var awaitingReturn = readIds(tag, "returns");
        var history = new Siege.History(tag.getInt("defeats"), tag.getInt("bestClearedWave"), tag.getLong("lastEarned"),
                tag.getInt("lastBosses"), waveNumbers(tag, "bossVictories"), tag.getLong("researchPoints"));
        var returns = new HashMap<UUID, Integer>();
        boolean legacy = !tag.contains("returnDefeats");
        var records = tag.getList(legacy ? "completedReturns" : "returnDefeats", Tag.TAG_COMPOUND);
        for (int index = 0; index < records.size(); index++) {
            var entry = records.getCompound(index);
            if (!entry.hasUUID("player")) continue;
            var id = entry.getUUID("player");
            if (!legacy || !awaitingReturn.contains(id)) returns.put(id, entry.getInt("defeat"));
        }
        if (legacy) awaitingReturn.forEach(id -> returns.put(id, history.defeats()));
        long battleId = Math.max(Siege.FIRST_BATTLE, tag.getLong("battleId"));
        var research = readResearch(tag.getCompound("research"));
        SiegeData data;
        if (tag.contains("center")) {
            var center = cell(BlockPos.of(tag.getLong("center")));
            var defenders = readIds(tag, "defenders");
            var stage = format == 1 ? Siege.Stage.PREPARATION : Siege.Stage.valueOf(tag.getString("stage"));
            Wave wave = format == 1 ? formatOneWave(tag.getInt("wave"), center) : readWave(tag);
            var enemies = readIds(tag, "enemies");
            var savedRanks = tag.getCompound("enemyRanks");
            var ranks = new HashMap<UUID, Wave.Rank>();
            for (var id : enemies) {
                if (savedRanks.contains(id.toString())) ranks.put(id, Wave.Rank.valueOf(savedRanks.getString(id.toString())));
            }
            var current = new Siege.View(center, tag.getDouble("health"), wave,
                    tag.getInt("ticks"), stage, defenders, readIds(tag, "fallen"), tag.getInt("deployed"),
                    lastHits(enemies, tag.getCompound("hits"), worldTime), readRewards(tag), readAssets(tag),
                    readRevivals(tag, "revivals"), ranks,
                    // Formats 28 and 29 stored the studies but had no bonus in the saved core health.
                    format == 28 || format == 29 ? Set.of() : research.learned());
            data = new SiegeData(new Siege(planner, current, battleId, history, awaitingReturn, returns));
            data.siege.restoreDefeatedBosses(waveNumbers(tag, "defeatedBosses"));
            ShopDelivery.load(data.siege, tag);
            data.missing.load(data.siege, tag);
            for (var item : tag.getList("breaches", Tag.TAG_COMPOUND)) {
                var entry = (CompoundTag) item;
                var block = new Breach.Block(entry.getString("block"), entry.getInt("strength"));
                long tick = entry.contains("lastBlow") ? entry.getLong("lastBlow") : CoreAttack.NEVER_HIT;
                data.siege.restoreBreach(cell(BlockPos.of(entry.getLong("pos"))),
                        new Breach.Damage(block, entry.getInt("remaining"), tick,
                                tick <= worldTime ? readIds(entry, "attackers") : Set.of()));
            }
            if (tag.hasUUID("builder")) {
                data.siege.restoreBuilder(new Builder(tag.getUUID("builder"), tag.getInt("supply")));
            }
            if (tag.hasUUID("golem")) {
                // A siege checkpoint can be newer than the overworld clock in level.dat.
                data.siege.restoreGolem(new GolemCombat(tag.getUUID("golem"),
                        Math.min(worldTime, tag.getLong("golemLastTick")), tag.getInt("golemElapsed"),
                        readIds(tag, "golemWarned")));
            }
            data.awaitingEnemies = format == 2 && stage == Siege.Stage.BATTLE && tag.getInt("deployed") > 0;
            if (data.awaitingEnemies()) data.deathsDuringRecount.addAll(readIds(tag, "deathsDuringRecount"));
        } else {
            Siege.View last = null;
            if (tag.contains("lastDefeat", Tag.TAG_COMPOUND)) {
                var defeat = tag.getCompound("lastDefeat");
                var wave = readWave(defeat);
                last = new Siege.View(cell(BlockPos.of(defeat.getLong("center"))), 0, wave, 0, Siege.Stage.DEFEAT,
                        readIds(defeat, "defenders"), readIds(defeat, "fallen"), wave.count(),
                        Map.of(), WaveRewards.NONE, BaseAssets.EMPTY);
            }
            data = new SiegeData(new Siege(planner, last, battleId, history, awaitingReturn, returns));
        }
        data.siege.restoreRevivals(readRevivals(tag, "completedRevivals"));
        var members = readIds(tag, "siegeMembers");
        if (!tag.contains("siegeMembers")) {
            data.siege.view().ifPresent(view -> members.addAll(view.revivals().keySet()));
            members.addAll(data.siege.completedRevivals().keySet());
        }
        data.siege.restoreInventoryLosses(members, readSequences(tag, "inventoryLosses"),
                readSequences(tag, "receiptsOnPause"));
        data.siege.restoreAdmissionResets(readSequences(tag, "admissionResets"));
        data.siege.restoreObserverOutcomes(readObserverOutcomes(tag, returns));
        for (var item : tag.getList("lossesBeforeDeath", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            data.siege.recordPriorLosses(entry.getUUID("player"), entry.getInt("lossSequence"));
        }
        if (tag.contains("miningGeneration") || tag.contains("miningExit", Tag.TAG_LONG)) {
            var entries = new HashMap<UUID, Cell>();
            var list = tag.getList("miningEntrances", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                var item = list.getCompound(i);
                if (item.hasUUID("player") && item.contains("gate", Tag.TAG_LONG)) {
                    entries.put(item.getUUID("player"), cell(BlockPos.of(item.getLong("gate"))));
                }
            }
            Cell exit = tag.contains("miningExit", Tag.TAG_LONG) ? cell(BlockPos.of(tag.getLong("miningExit"))) : null;
            long generation = tag.getLong("miningGeneration");
            long next = Math.max(generation, tag.getLong("nextMiningGeneration"));
            Cell planned = tag.contains("miningNextExit", Tag.TAG_LONG) ? cell(BlockPos.of(tag.getLong("miningNextExit"))) : null;
            data.siege.restoreExpeditions(new Expeditions(generation, next, exit, entries, planned,
                    tag.getBoolean("miningDrillsPlanned")));
        }
        for (var item : tag.getList("autoDrills", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            var stopped = new HashSet<Integer>();
            for (int column : entry.getIntArray("stopped")) stopped.add(column);
            var saved = new AutoDrill.State(GearRarity.valueOf(entry.getString("rarity")), entry.getLong("fuel"),
                    entry.getInt("depth"), entry.getInt("progress"), entry.getInt("next"),
                    entry.getInt("duration"), stopped);
            data.siege.restoreDrill(cell(BlockPos.of(entry.getLong("pos"))), saved);
        }
        // Validate targeting and projectile ranges against the technologies of the saved world.
        data.siege.restoreResearch(research);
        data.siege.restoreRecalls(readSequences(tag, "recallsUsed"));
        for (var item : tag.getList(tag.contains("weapons") ? "weapons" : "turrets", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            var kind = entry.contains("kind") ? Weapon.Kind.valueOf(entry.getString("kind")) : Weapon.Kind.TURRET;
            var weapon = new Weapon(kind, GearRarity.valueOf(entry.getString("rarity")),
                    entry.getInt(entry.contains("ammo") ? "ammo" : "arrows"),
                    entry.getLong("battle"), entry.getLong("readyAt"), entry.getBoolean("bossFirst"));
            data.siege.restoreWeapon(cell(BlockPos.of(entry.getLong("pos"))), weapon);
        }
        long weaponTick = tag.contains("weaponTick") ? tag.getLong("weaponTick") : -1;
        for (var item : tag.getList("projectiles", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            long lastTick = entry.getLong("lastTick");
            if (format < 18) weaponTick = Math.max(weaponTick, lastTick);
            var origin = cell(BlockPos.of(entry.getLong("pos")));
            var vector = readDirection(origin, entry);
            data.siege.restoreProjectile(new Projectile(entry.getLong("battle"), origin,
                    Weapon.Kind.valueOf(entry.getString("kind")), vector, entry.getInt("range"), entry.getInt("remaining"),
                    entry.getDouble("damage"), entry.getInt("age"), Math.min(worldTime, lastTick),
                    entry.contains("leaving") ? entry.getBoolean("leaving") : entry.getInt("age") == 0));
        }
        data.siege.restoreWeaponTick(weaponTick, worldTime);
        for (var item : tag.getList("pushProtection", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            data.siege.restorePushProtection(entry.getUUID("enemy"), entry.getLong("until"));
        }
        if (tag.contains("permanent")) data.siege.restorePermanent(readPermanent(tag.getCompound("permanent"), history.lastBosses()));
        else if (tag.getBoolean("repairDiscountUnlocked")) data.siege.unlockRepairDiscount();
        if (tag.getBoolean("paused")) data.siege.pauseIfNeeded(List.of());
        return data;
    }

    private static Set<Integer> waveNumbers(CompoundTag tag, String key) {
        var numbers = new HashSet<Integer>();
        for (int wave : tag.getIntArray(key)) numbers.add(wave);
        return numbers;
    }

    private static Projectile.Vector readDirection(Cell origin, CompoundTag entry) {
        if (entry.contains("dx", Tag.TAG_STRING)) {
            return new Projectile.Vector(new BigDecimal(entry.getString("dx")), new BigDecimal(entry.getString("dy")),
                    new BigDecimal(entry.getString("dz")));
        }
        // Format 16 had either an absolute aim point or a unit vector.
        if (entry.contains("aimX")) {
            return Projectile.Point.center(origin).to(new Projectile.Point(
                    entry.getDouble("aimX"), entry.getDouble("aimY"), entry.getDouble("aimZ")));
        }
        return new Projectile.Vector(BigDecimal.valueOf(entry.getDouble("dx")), BigDecimal.valueOf(entry.getDouble("dy")),
                BigDecimal.valueOf(entry.getDouble("dz")));
    }

    private static Map<UUID, Siege.Revival> readRevivals(CompoundTag tag, String key) {
        var pending = new HashMap<UUID, Siege.Revival>();
        for (var item : tag.getList(key, Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            pending.put(entry.getUUID("player"), readRevival(entry));
        }
        return pending;
    }

    private static Map<UUID, Siege.ObserverOutcome> readObserverOutcomes(CompoundTag tag, Map<UUID, Integer> returns) {
        var outcomes = new HashMap<UUID, Siege.ObserverOutcome>();
        if (tag.contains("fallenAtDefeat")) {
            var fallen = readIds(tag, "fallenAtDefeat");
            returns.forEach((id, defeat) -> outcomes.put(id,
                    new Siege.ObserverOutcome(defeat, fallen.contains(id), Siege.Revival.NONE, defeat, Siege.NO_BATTLE, 0)));
        }
        for (var item : tag.getList("observerOutcomes", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            int defeat = entry.getInt("defeat");
            int sequence = Math.max(defeat, entry.getInt("lossSequence"));
            // Before the separate counter, a replay could advance the personal
            // sequence beyond the world's losses. The preceding receipt then predates this outcome.
            int prior = entry.contains("lossesBeforeDeath") ? entry.getInt("lossesBeforeDeath")
                    : sequence > defeat ? sequence - 1 : 0;
            outcomes.put(entry.getUUID("player"), new Siege.ObserverOutcome(defeat,
                    entry.getBoolean("fallen"), readRevival(entry), sequence, entry.getLong("lossBattle"), prior));
        }
        return outcomes;
    }

    private static Siege.Revival readRevival(CompoundTag entry) {
        return revival(entry.getLong("battle"), entry.getBoolean("rollback"), entry.getLong("sequence"));
    }

    private static CompoundTag writeRevival(UUID id, Siege.Revival revival) {
        var entry = new CompoundTag();
        entry.putUUID("player", id);
        entry.putLong("battle", revival.battle());
        entry.putBoolean("rollback", revival.rollback());
        entry.putLong("sequence", revival.sequence());
        return entry;
    }

    private static ListTag writeRevivals(Map<UUID, Siege.Revival> records) {
        var result = new ListTag();
        records.forEach((id, revival) -> result.add(writeRevival(id, revival)));
        return result;
    }

    void recordObserver(UUID id, CompoundTag player) {
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        siege.beginObservation(id, observation(saved));
        saveObservation(player, siege.nextRevival(id), true, siege.lossSequence(id));
        player.getCompound(Player.PERSISTED_NBT_TAG).putLong(INVENTORY_AT_FALL, saved.getLong(INVENTORY_LOSS));
    }

    void recordRevival(UUID id, Siege.Revival revival, CompoundTag player) {
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        saveObservation(player, revival, false, siege.settledLosses(id, observation(saved)));
    }

    private void saveObservation(CompoundTag player, Siege.Revival event, boolean fallen, int settled) {
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        saved.putLong(REVIVED, fallen ? Siege.NO_BATTLE : event.battle());
        saved.putBoolean(ROLLBACK, event.rollback());
        saved.putLong(REVIVAL_SEQUENCE, event.sequence());
        saved.remove(REVIVED_HEALTH);
        saved.putLong(OBSERVED, event.battle());
        saved.putInt(OBSERVED_DEFEATS, siege.history().defeats());
        saved.putInt(OBSERVER_LOSS, settled);
        player.put(Player.PERSISTED_NBT_TAG, saved);
        setDirty();
    }

    private static int settledDefeat(CompoundTag saved) {
        // The teleport receipt is a fallback for records predating separate observer outcomes.
        return saved.contains(OBSERVER_LOSS) ? saved.getInt(OBSERVER_LOSS)
                : Math.max(saved.getInt(OBSERVED_DEFEATS), saved.getInt(RETURNED));
    }

    boolean losingInventory(UUID id) {
        return discardingInventory.contains(id) || siege.losingInventory(id);
    }

    private CompoundTag reconcileAdmission(UUID id, CompoundTag player) {
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        var previous = observation(saved);
        var reset = siege.reconcileAdmission(id, saved.getLong(ADMISSION_RESET), heartGrant(saved), previous);
        if (reset.worldChanged()) setDirty();
        if (!reset.clear()) return saved;
        if (reset.settleReturn()) recordObserverSettlement(id, saved, previous);
        saved.putLong(ADMISSION_RESET, reset.sequence());
        saved.putInt(HEARTS_SIEGE, -1);
        saved.remove(HEARTS_ADMISSION);
        saved.remove(INVENTORY_AT_GRANT);
        saved.remove(CREDITED_HEARTS);
        saved.remove(INVENTORY_AT_FALL);
        if (previous.fallen()) {
            saved.putBoolean(ROLLBACK, true);
        } else {
            // A completed return leaves the cursor with its owner, outside the next siege.
            saved.remove(OBSERVED);
            saved.remove(REVIVED);
            saved.remove(ROLLBACK);
            saved.remove(REVIVAL_SEQUENCE);
        }
        player.put(Player.PERSISTED_NBT_TAG, saved);
        return saved;
    }

    boolean applyInventoryLoss(UUID id, CompoundTag player, Runnable discardInventory) {
        var saved = reconcileAdmission(id, player);
        var loss = siege.reconcileInventoryLoss(id, saved.getLong(INVENTORY_LOSS),
                saved.contains(INVENTORY_AT_FALL) ? saved.getLong(INVENTORY_AT_FALL) : -1, observation(saved),
                heartGrant(saved));
        if (loss.worldChanged()) setDirty();
        if (!loss.discard() || !discardingInventory.add(id)) return false;
        try {
            // Menus such as beacons can drop a payment synchronously during close.
            discardInventory.run();
            ObserverItems.discard(saved);
            saved.remove(INVENTORY_AT_FALL);
            saved.putLong(INVENTORY_LOSS, loss.sequence());
            player.put(Player.PERSISTED_NBT_TAG, saved);
            return true;
        } finally {
            discardingInventory.remove(id);
        }
    }

    private static Siege.HeartGrant heartGrant(CompoundTag saved) {
        // The first admission receipts predate the counter and can only establish a first loss.
        return new Siege.HeartGrant(saved.getInt(HEARTS_SIEGE), saved.getDouble(CREDITED_HEARTS),
                saved.contains(HEARTS_ADMISSION), saved.getLong(INVENTORY_AT_GRANT));
    }

    private static void writeHeartGrant(CompoundTag player, Siege.HeartGrant grant) {
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        saved.putInt(HEARTS_SIEGE, grant.afterDefeats());
        saved.putDouble(CREDITED_HEARTS, grant.credited());
        if (grant.admitted()) {
            saved.putInt(HEARTS_ADMISSION, grant.afterDefeats());
            saved.putLong(INVENTORY_AT_GRANT, grant.atGrant());
        }
        player.put(Player.PERSISTED_NBT_TAG, saved);
    }

    boolean clearPreviousHearts(CompoundTag player, double equipped) {
        var grant = heartGrant(player.getCompound(Player.PERSISTED_NBT_TAG));
        if (!siege.clearPreviousHearts(grant.afterDefeats())) return false;
        if (grant.afterDefeats() >= 0 && !siege.beforeHeartSiege(grant)) writeHeartGrant(player, grant.including(equipped));
        return true;
    }

    static void forgetCreditedHearts(CompoundTag player) {
        player.getCompound(Player.PERSISTED_NBT_TAG).remove(CREDITED_HEARTS);
    }

    static Optional<WaveRewards.Health> applyHearts(Siege siege, UUID id, CompoundTag player, double health,
                                                   double previous, double equipped, boolean alive) {
        var grant = heartGrant(player.getCompound(Player.PERSISTED_NBT_TAG));
        return siege.applyHearts(id, grant, health, previous, equipped, alive).map(change -> {
            writeHeartGrant(player, change.grant());
            return change.health();
        });
    }

    void restoreCondition(UUID id, CompoundTag player, Supplier<Float> health, Consumer<Float> setHealth,
                          Runnable respawn, Runnable discardInventory) {
        // A replay can finish with the player still online, without another login.
        applyInventoryLoss(id, player, discardInventory);
        reconcileReturn(id, player);
        settleObserverLoss(id, player, respawn);
        restoreObserver(id, player, health.get(), setHealth);
    }

    void settleObserverLoss(UUID id, CompoundTag player, Runnable respawn) {
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        var previous = observation(saved);
        var loss = siege.observerLoss(id, previous);
        if (loss == Siege.ObserverLoss.NONE) return;
        saved.remove(INVENTORY_AT_FALL);
        if (loss == Siege.ObserverLoss.RECOVER_BEFORE_CORE) {
            saved.putBoolean(RETURN_PENDING, true);
            recordRevival(id, previous.event().afterRollback(), player);
            respawn.run();
            return;
        }
        saved.remove(OBSERVED);
        saved.remove(OBSERVED_DEFEATS);
        saved.remove(REVIVED);
        saved.remove(ROLLBACK);
        saved.remove(REVIVAL_SEQUENCE);
        ObserverItems.discard(saved);
        recordObserverSettlement(id, saved, previous);
        if (siege.awaitingSafeReturn(id)) saved.putBoolean(RETURN_PENDING, true);
        player.put(Player.PERSISTED_NBT_TAG, saved);
        if (loss == Siege.ObserverLoss.RESPAWN) {
            saved.remove(REVIVED_HEALTH);
            respawn.run();
        }
    }

    private void recordObserverSettlement(UUID id, CompoundTag saved, Siege.Observation previous) {
        saved.putInt(OBSERVER_LOSS, siege.settledLosses(id, previous));
        saved.putLong(LOSS_BATTLE, siege.settledBattle(id));
    }

    boolean canClaimItems(CompoundTag saved) {
        return observation(saved).canClaimItems(siege.history(), saved.contains(ADMISSION_RESET));
    }

    private static Siege.Observation observation(CompoundTag saved) {
        long fell = saved.getLong(OBSERVED);
        long revived = saved.getLong(REVIVED);
        var event = revival(Math.max(fell, revived), saved.getBoolean(ROLLBACK), saved.getLong(REVIVAL_SEQUENCE));
        var receipt = new Siege.LossReceipt(settledDefeat(saved), saved.getLong(LOSS_BATTLE),
                saved.getInt(RETURNED), saved.getInt(RETURN_PENDING) > 0);
        return new Siege.Observation(event, saved.getInt(OBSERVED_DEFEATS), fell > revived, receipt);
    }

    private static Siege.Revival revival(long battle, boolean rollback, long sequence) {
        // Early format 5 saves only identified the battle.
        if (battle == Siege.NO_BATTLE) return Siege.Revival.NONE;
        return new Siege.Revival(battle, rollback, Math.max(1, sequence));
    }

    void reconcileRevival(UUID id, CompoundTag player) {
        var saved = reconcileAdmission(id, player);
        if (siege.reconcileRevival(id, observation(saved))) setDirty();
    }

    void restoreObserver(UUID id, CompoundTag player, float health, Consumer<Float> setHealth) {
        reconcileRevival(id, player);
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        switch (siege.observerMode(id, observation(saved))) {
            case REPLAY -> {
                // Preserve both the receipt and actual health while the older battle catches up.
                if (!saved.contains(REVIVED_HEALTH)) saved.putFloat(REVIVED_HEALTH, health);
            }
            case WATCH -> saveObservation(player, siege.nextRevival(id), true, siege.lossSequence(id));
            case INACTIVE -> {
                if (saved.contains(REVIVED_HEALTH)) {
                    float previous = saved.getFloat(REVIVED_HEALTH);
                    saved.remove(REVIVED_HEALTH);
                    setHealth.accept(previous);
                }
                return;
            }
        }
        setHealth.accept(Siege.OBSERVER_HEALTH);
    }

    void recordReturn(UUID id, CompoundTag player) {
        var persisted = player.getCompound(Player.PERSISTED_NBT_TAG);
        persisted.putInt(RETURNED, siege.returnReceipt(id, observation(persisted)));
        persisted.remove(RETURN_PENDING);
        player.put(Player.PERSISTED_NBT_TAG, persisted);
        setDirty();
    }

    void reconcileReturn(UUID id, CompoundTag player) {
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        if (saved.getLong(LOSS_BATTLE) == Siege.NO_BATTLE && settledDefeat(saved) > 0) {
            long battle = siege.legacyLossBattle(id, observation(saved));
            if (battle != Siege.NO_BATTLE) saved.putLong(LOSS_BATTLE, battle);
        }
        if (siege.reconcileReturn(id, observation(saved))) setDirty();
    }

    boolean awaitingEnemies() {
        return awaitingEnemies && siege.battleId() == Siege.FIRST_BATTLE;
    }

    void onJoin(Participant member) {
        onJoin(member, List.of(member));
    }

    void onJoin(Participant member, List<Participant> online) {
        if (siege.onJoin(member, online)) setDirty();
    }

    void preparationAccessChanged(Participant member) {
        if (!readable()) return;
        siege.view().filter(view -> view.stage() == Siege.Stage.PREPARATION).ifPresent(view -> {
            if (siege.paused()) {
                member.paused(view);
                return;
            }
            if (siege.admit(member)) setDirty();
            member.accessChanged(view);
        });
    }

    void afterReturn(Participant member, List<Participant> online) {
        siege.votingAccessChanged(member, online);
        siege.view().ifPresent(view -> {
            if (view.stage() == Siege.Stage.PREPARATION) preparationAccessChanged(member);
            else onJoin(member, online);
        });
    }

    boolean onLogout(Participant member, List<Participant> remaining, Runnable checkpoint) {
        mining.logout(member.id());
        boolean paused = siege.disconnected(member, remaining);
        // PlayerList saves the departing player's inventory immediately after this event.
        // After defeat the roster is empty, but the last voter leaves a paused countdown.
        if (siege.siegeMembers().contains(member.id())
                || siege.research().open() && remaining.stream().noneMatch(p -> siege.researchAccess(p) == Research.Access.ALLOWED)
                || siege.permanent().open() && remaining.stream().noneMatch(siege::canChoosePermanent)) checkpoint.run();
        return paused;
    }

    // Format 2 has no UUID list. A loaded mob can die before the last defence chunk becomes ready.
    boolean recountEnemy(long battle, UUID enemy, int wave) {
        if (siege.expired(battle) || battle == Siege.NO_BATTLE || deathsDuringRecount.contains(enemy)) return false;
        var view = siege.view().orElseThrow();
        if (wave != 0 && wave != view.wave().number()) return false;
        var known = new HashSet<>(view.enemies());
        if (known.add(enemy)) siege.restoreEnemies(known);
        return true;
    }

    void restoreEnemies(Map<Siege.Dimension, Set<UUID>> loaded, List<Participant> online) {
        var enemies = new HashSet<UUID>();
        loaded.values().forEach(enemies::addAll);
        // The defence area can load before a known enemy's own chunk in another dimension.
        for (var id : siege.view().orElseThrow().enemies()) {
            if (missing.hasSnapshot(siege.battleId(), id)) enemies.add(id);
        }
        enemies.removeAll(deathsDuringRecount);
        siege.restoreEnemies(enemies);
        awaitingEnemies = false;
        deathsDuringRecount.clear();
        setDirty();
        online.forEach(member -> siege.onJoin(member, online));
    }

    private static Map<UUID, Long> lastHits(Set<UUID> enemies, CompoundTag saved, long worldTime) {
        var hits = new HashMap<UUID, Long>();
        for (var id : enemies) {
            hits.put(id, saved.contains(id.toString()) ? Math.min(worldTime, saved.getLong(id.toString())) : CoreAttack.NEVER_HIT);
        }
        return hits;
    }

    private static BaseAssets readAssets(CompoundTag tag) {
        var shop = new HashSet<String>();
        tag.getList("shop", Tag.TAG_STRING).forEach(item -> shop.add(item.getAsString()));
        var works = new HashMap<Cell, String>();
        var list = tag.getList("works", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var entry = list.getCompound(i);
            if (entry.contains("pos", Tag.TAG_LONG) && entry.contains("block", Tag.TAG_STRING)) {
                works.put(cell(BlockPos.of(entry.getLong("pos"))), entry.getString("block"));
            }
        }
        var stored = tag.getCompound("stock");
        var stock = new HashMap<String, BigInteger>();
        for (var item : stored.getAllKeys()) {
            var bytes = stored.getByteArray(item);
            if (bytes.length == 0) continue;
            var count = new BigInteger(bytes);
            if (count.signum() > 0) stock.put(item, count);
        }
        long coins = tag.getLong("coins");
        return new BaseAssets(coins, shop, works, stock, Math.max(coins, tag.getLong("earnedCoins")));
    }

    private static void writeAssets(CompoundTag tag, BaseAssets assets) {
        tag.putLong("coins", assets.coins());
        tag.putLong("earnedCoins", assets.earned());
        var shop = new ListTag();
        assets.shop().forEach(item -> shop.add(StringTag.valueOf(item)));
        tag.put("shop", shop);
        var works = new ListTag();
        assets.builderWorks().forEach((part, block) -> {
            var entry = new CompoundTag();
            entry.putLong("pos", pos(part).asLong());
            entry.putString("block", block);
            works.add(entry);
        });
        tag.put("works", works);
        var stock = new CompoundTag();
        assets.stock().forEach((item, count) -> stock.putByteArray(item, count.toByteArray()));
        tag.put("stock", stock);
    }

    private static Research readResearch(CompoundTag tag) {
        var learned = new HashSet<Technology>();
        for (var item : tag.getList("learned", Tag.TAG_STRING)) learned.add(Technology.valueOf(item.getAsString()));
        var votes = new HashMap<UUID, Research.Vote>();
        for (var item : tag.getList("votes", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            votes.put(entry.getUUID("player"), new Research.Vote(entry.getBoolean("support"), entry.getInt("number")));
        }
        var target = tag.contains("technology") ? Technology.valueOf(tag.getString("technology")) : null;
        return new Research(tag.getLong("revision"), learned, target, tag.getInt("ticks"), votes);
    }

    private static CompoundTag writeResearch(Research research) {
        var tag = new CompoundTag();
        tag.putLong("revision", research.revision());
        var learned = new ListTag();
        research.learned().stream().sorted().forEach(tech -> learned.add(StringTag.valueOf(tech.name())));
        tag.put("learned", learned);
        if (research.technology() != null) tag.putString("technology", research.technology().name());
        tag.putInt("ticks", research.ticksLeft());
        var votes = new ListTag();
        research.votes().forEach((player, vote) -> {
            var entry = new CompoundTag();
            entry.putUUID("player", player);
            entry.putBoolean("support", vote.support());
            entry.putInt("number", vote.number());
            votes.add(entry);
        });
        tag.put("votes", votes);
        return tag;
    }

    private static PermanentRewards readPermanent(CompoundTag tag, int bosses) {
        var unlocked = new HashSet<Reward>();
        for (var item : tag.getList("unlocked", Tag.TAG_STRING)) unlocked.add(Reward.valueOf(item.getAsString()));
        var offered = tag.getList("options", Tag.TAG_STRING).stream()
                .map(item -> Reward.valueOf(item.getAsString())).toList();
        var votes = new HashMap<UUID, PermanentRewards.Vote>();
        for (var item : tag.getList("votes", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            votes.put(entry.getUUID("player"), new PermanentRewards.Vote(
                    Reward.valueOf(entry.getString("reward")), entry.getInt("number")));
        }
        var granted = tag.contains("result") ? List.of(Reward.valueOf(tag.getString("result")))
                : tag.getList("granted", Tag.TAG_STRING).stream().map(item -> Reward.valueOf(item.getAsString())).toList();
        int ticks = tag.getInt("ticks");
        int total = tag.contains("total") ? tag.getInt("total") : ticks > 0 ? 1 + bosses : granted.size();
        return new PermanentRewards(unlocked, offered, ticks, votes, granted, total);
    }

    private static CompoundTag writePermanent(PermanentRewards rewards) {
        var tag = new CompoundTag();
        var unlocked = new ListTag();
        rewards.unlocked().stream().sorted().forEach(reward -> unlocked.add(StringTag.valueOf(reward.name())));
        tag.put("unlocked", unlocked);
        var options = new ListTag();
        rewards.options().forEach(reward -> options.add(StringTag.valueOf(reward.name())));
        tag.put("options", options);
        tag.putInt("ticks", rewards.ticksLeft());
        var votes = new ListTag();
        rewards.votes().forEach((player, vote) -> {
            var entry = new CompoundTag();
            entry.putUUID("player", player);
            entry.putString("reward", vote.reward().name());
            entry.putInt("number", vote.number());
            votes.add(entry);
        });
        tag.put("votes", votes);
        var granted = new ListTag();
        rewards.granted().forEach(reward -> granted.add(StringTag.valueOf(reward.name())));
        tag.put("granted", granted);
        tag.putInt("total", rewards.total());
        return tag;
    }

    private static WaveRewards readRewards(CompoundTag tag) {
        var earned = new EnumMap<Bonus, Integer>(Bonus.class);
        for (var bonus : Bonus.values()) {
            int count = tag.getCompound("earned").getInt(bonus.name());
            if (count > 0) earned.put(bonus, count);
        }
        var votes = new HashMap<UUID, WaveRewards.Vote>();
        var saved = tag.getCompound("votes");
        var numbers = tag.getCompound("voteNumbers");
        for (var key : saved.getAllKeys()) {
            var bonus = Bonus.valueOf(saved.getString(key));
            votes.put(UUID.fromString(key), new WaveRewards.Vote(bonus, Math.max(1, numbers.getInt(key))));
        }
        var last = tag.contains("last") ? Bonus.valueOf(tag.getString("last")) : null;
        if (!tag.contains("rewardOptions")) return new WaveRewards(earned, last, votes);
        var options = tag.getList("rewardOptions", Tag.TAG_STRING).stream()
                .map(item -> Bonus.valueOf(item.getAsString())).toList();
        return new WaveRewards(earned, last, votes, options);
    }

    private static void writeRewards(CompoundTag tag, WaveRewards rewards) {
        var earned = new CompoundTag();
        rewards.earned().forEach((bonus, count) -> earned.putInt(bonus.name(), count));
        tag.put("earned", earned);
        if (rewards.last() != null) tag.putString("last", rewards.last().name());
        var votes = new CompoundTag();
        var numbers = new CompoundTag();
        rewards.votes().forEach((id, vote) -> {
            votes.putString(id.toString(), vote.bonus().name());
            numbers.putInt(id.toString(), vote.number());
        });
        tag.put("votes", votes);
        tag.put("voteNumbers", numbers);
        var options = new ListTag();
        rewards.options().forEach(bonus -> options.add(StringTag.valueOf(bonus.name())));
        tag.put("rewardOptions", options);
    }

    private static Map<UUID, Long> readSequences(CompoundTag tag, String key) {
        var result = new HashMap<UUID, Long>();
        for (var item : tag.getList(key, Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            result.put(entry.getUUID("player"), entry.getLong("sequence"));
        }
        return result;
    }

    private static ListTag writeSequences(Map<UUID, Long> sequences) {
        var records = new ListTag();
        sequences.forEach((id, sequence) -> {
            var entry = new CompoundTag();
            entry.putUUID("player", id);
            entry.putLong("sequence", sequence);
            records.add(entry);
        });
        return records;
    }

    private static Set<UUID> readIds(CompoundTag tag, String key) {
        var ids = new HashSet<UUID>();
        for (var id : tag.getList(key, Tag.TAG_INT_ARRAY)) ids.add(NbtUtils.loadUUID(id));
        return ids;
    }

    private static ListTag writeIds(Set<UUID> ids) {
        var list = new ListTag();
        ids.forEach(id -> list.add(NbtUtils.createUUID(id)));
        return list;
    }

    private static Wave formatOneWave(int number, Cell center) {
        var from = center.z() < 0 ? Wave.From.SOUTH : Wave.From.NORTH;
        return new Wave(number, 1, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, (number + 3) * 2, from)));
    }

    private static Wave readWave(CompoundTag tag) {
        var groups = new ArrayList<Wave.Group>();
        var list = tag.getList("groups", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var group = list.getCompound(i);
            var rank = group.contains("rank") ? Wave.Rank.valueOf(group.getString("rank")) : Wave.Rank.REGULAR;
            groups.add(new Wave.Group(Wave.Enemy.valueOf(group.getString("enemy")), group.getInt("count"),
                    Wave.From.valueOf(group.getString("direction")), rank, group.getBoolean("builder")));
        }
        Cell portal = tag.contains("invasionPortal", Tag.TAG_LONG) ? cell(BlockPos.of(tag.getLong("invasionPortal"))) : null;
        return new Wave(tag.getInt("wave"), tag.getInt("participants"), groups, portal, tag.getInt("rushPercent"));
    }

    private static void writeBattle(CompoundTag tag, Siege.View view) {
        tag.putLong("center", pos(view.center()).asLong());
        tag.put("defenders", writeIds(view.defenders()));
        tag.put("fallen", writeIds(view.fallen()));
        tag.putInt("wave", view.wave().number());
        tag.putInt("participants", view.wave().participants());
        tag.putInt("rushPercent", view.wave().rushPercent());
        if (view.wave().portal() != null) tag.putLong("invasionPortal", pos(view.wave().portal()).asLong());
        var groups = new ListTag();
        for (var group : view.wave().groups()) {
            var saved = new CompoundTag();
            saved.putString("enemy", group.enemy().name());
            saved.putString("rank", group.rank().name());
            if (group.builder()) saved.putBoolean("builder", true);
            saved.putInt("count", group.count());
            saved.putString("direction", group.direction().name());
            groups.add(saved);
        }
        tag.put("groups", groups);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (!readable()) return unsupported.copy();
        tag.putInt("format", awaitingEnemies() ? 2 : FORMAT);
        if (awaitingEnemies()) tag.put("deathsDuringRecount", writeIds(deathsDuringRecount));
        tag.putLong("battleId", siege.battleId());
        tag.put("permanent", writePermanent(siege.permanent()));
        tag.put("research", writeResearch(siege.research()));
        tag.put("recallsUsed", writeSequences(siege.recallsUsed()));
        tag.putBoolean("paused", siege.paused());
        var expeditions = siege.expeditions();
        tag.putLong("miningGeneration", expeditions.generation());
        tag.putLong("nextMiningGeneration", expeditions.next());
        if (expeditions.drillsPlanned()) tag.putBoolean("miningDrillsPlanned", true);
        if (expeditions.plannedExit() != null) tag.putLong("miningNextExit", pos(expeditions.plannedExit()).asLong());
        if (expeditions.exit() != null) tag.putLong("miningExit", pos(expeditions.exit()).asLong());
        if (!expeditions.entrances().isEmpty()) {
            var entries = new ListTag();
            expeditions.entrances().forEach((id, gate) -> {
                var entry = new CompoundTag();
                entry.putUUID("player", id);
                entry.putLong("gate", pos(gate).asLong());
                entries.add(entry);
            });
            tag.put("miningEntrances", entries);
        }
        var machines = new ListTag();
        for (var cell : siege.installedDrills()) {
            var drill = siege.drillAt(cell).orElseThrow();
            var entry = new CompoundTag();
            entry.putLong("pos", pos(cell).asLong());
            entry.putString("rarity", drill.rarity().name());
            entry.putLong("fuel", drill.fuel());
            entry.putInt("depth", drill.depth());
            entry.putInt("progress", drill.progress());
            entry.putInt("next", drill.next());
            entry.putInt("duration", drill.duration());
            entry.putIntArray("stopped", drill.stopped().stream().mapToInt(Integer::intValue).sorted().toArray());
            machines.add(entry);
        }
        tag.put("autoDrills", machines);
        var weapons = new ListTag();
        for (var cell : siege.installedWeapons()) {
            var weapon = siege.weaponAt(cell).orElseThrow();
            var entry = new CompoundTag();
            entry.putLong("pos", pos(cell).asLong());
            entry.putString("kind", weapon.kind().name());
            entry.putString("rarity", weapon.rarity().name());
            entry.putInt("ammo", weapon.ammo());
            entry.putLong("battle", weapon.battle());
            entry.putLong("readyAt", weapon.readyAt());
            if (weapon.bossFirst()) entry.putBoolean("bossFirst", true);
            weapons.add(entry);
        }
        tag.put("weapons", weapons);
        tag.putLong("weaponTick", siege.weaponTick());
        var protection = new ListTag();
        siege.pushProtection().forEach((enemy, until) -> {
            var entry = new CompoundTag();
            entry.putUUID("enemy", enemy);
            entry.putLong("until", until);
            protection.add(entry);
        });
        tag.put("pushProtection", protection);
        var projectiles = new ListTag();
        for (var projectile : siege.projectiles()) {
            var entry = new CompoundTag();
            entry.putLong("battle", projectile.battle());
            entry.putLong("pos", pos(projectile.origin()).asLong());
            entry.putString("kind", projectile.kind().name());
            entry.putString("dx", projectile.vector().x().toString());
            entry.putString("dy", projectile.vector().y().toString());
            entry.putString("dz", projectile.vector().z().toString());
            entry.putInt("range", projectile.range());
            entry.putInt("remaining", projectile.remaining());
            entry.putDouble("damage", projectile.damage());
            entry.putInt("age", projectile.age());
            entry.putLong("lastTick", projectile.lastTick());
            entry.putBoolean("leaving", projectile.leaving());
            projectiles.add(entry);
        }
        tag.put("projectiles", projectiles);
        tag.put("returns", writeIds(siege.pendingReturns()));
        tag.put("siegeMembers", writeIds(siege.siegeMembers()));
        tag.put("inventoryLosses", writeSequences(siege.inventoryLosses()));
        tag.put("receiptsOnPause", writeSequences(siege.receiptsOnPause()));
        tag.put("admissionResets", writeSequences(siege.admissionResets()));
        var outcomes = new ListTag();
        siege.observerOutcomes().forEach((id, outcome) -> {
            var entry = writeRevival(id, outcome.lastReturn());
            entry.putInt("defeat", outcome.defeat());
            entry.putInt("lossSequence", outcome.sequence());
            entry.putLong("lossBattle", outcome.battle());
            entry.putInt("lossesBeforeDeath", outcome.lossesBeforeDeath());
            entry.putBoolean("fallen", outcome.fallen());
            outcomes.add(entry);
        });
        tag.put("observerOutcomes", outcomes);
        var prior = new ListTag();
        siege.lossesBeforeDeath().forEach((id, sequence) -> {
            var entry = new CompoundTag();
            entry.putUUID("player", id);
            entry.putInt("lossSequence", sequence);
            prior.add(entry);
        });
        tag.put("lossesBeforeDeath", prior);
        var records = new ListTag();
        siege.returnDefeats().forEach((id, defeat) -> {
            var entry = new CompoundTag();
            entry.putUUID("player", id);
            entry.putInt("defeat", defeat);
            records.add(entry);
        });
        tag.put("returnDefeats", records);
        tag.putInt("defeats", siege.history().defeats());
        tag.putInt("bestClearedWave", siege.history().bestClearedWave());
        tag.putLong("lastEarned", siege.history().lastEarned());
        tag.putInt("lastBosses", siege.history().lastBosses());
        tag.putLong("researchPoints", siege.history().researchPoints());
        tag.putIntArray("bossVictories", siege.history().bossVictories().stream().mapToInt(Integer::intValue).sorted().toArray());
        siege.lastDefeat().ifPresent(view -> {
            var defeat = new CompoundTag();
            writeBattle(defeat, view);
            tag.put("lastDefeat", defeat);
        });
        tag.put("completedRevivals", writeRevivals(siege.completedRevivals()));
        siege.view().ifPresent(view -> {
            writeBattle(tag, view);
            tag.putIntArray("defeatedBosses", siege.defeatedBosses().stream().mapToInt(Integer::intValue).sorted().toArray());
            tag.put("revivals", writeRevivals(view.revivals()));
            tag.putDouble("health", view.health());
            tag.putString("stage", view.stage().name());
            tag.put("enemies", writeIds(view.enemies()));
            var ranks = new CompoundTag();
            view.enemyRanks().forEach((id, rank) -> ranks.putString(id.toString(), rank.name()));
            tag.put("enemyRanks", ranks);
            if (!view.enemies().isEmpty()) WaveRecovery.checkpoint(this, liveEnemies.apply(battleEntities.loaded()));
            missing.save(siege, tag);
            var breaches = new ListTag();
            siege.breaches().forEach((part, damage) -> {
                var entry = new CompoundTag();
                entry.putLong("pos", pos(part).asLong());
                entry.putString("block", damage.block().id());
                entry.putInt("strength", damage.block().strength());
                entry.putInt("remaining", damage.remaining());
                if (!damage.attackers().isEmpty()) {
                    entry.putLong("lastBlow", damage.tick());
                    entry.put("attackers", writeIds(damage.attackers()));
                }
                breaches.add(entry);
            });
            tag.put("breaches", breaches);
            var hits = new CompoundTag();
            view.lastCoreHits().forEach((id, tick) -> {
                if (tick != CoreAttack.NEVER_HIT) hits.putLong(id.toString(), tick);
            });
            tag.put("hits", hits);
            siege.builder().ifPresent(builder -> {
                tag.putUUID("builder", builder.enemy());
                tag.putInt("supply", builder.supply());
            });
            siege.golem().ifPresent(golem -> {
                tag.putUUID("golem", golem.boss());
                tag.putLong("golemLastTick", golem.lastTick());
                tag.putInt("golemElapsed", golem.elapsed());
                tag.put("golemWarned", writeIds(golem.warned()));
            });
            writeRewards(tag, view.rewards());
            writeAssets(tag, view.assets());
            ShopDelivery.save(siege, tag);
            tag.putInt("ticks", view.ticksLeft());
            tag.putInt("deployed", view.deployed());
        });
        return tag;
    }
}
