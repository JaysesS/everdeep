package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.siege.CoreRepair.Offer;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
import dev.jayse.everdeep.siege.CoreRepair.Result;
import dev.jayse.everdeep.siege.Research.Technology;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.LongFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class Siege {
    public static final int BASE_RADIUS = 32;
    public static final int DEFENCE_RADIUS = 64;
    public static final long NO_BATTLE = 0;
    public static final long FIRST_BATTLE = 1;
    public static final float OBSERVER_HEALTH = 1;
    private static final int CORE_HEALTH = 1000;
    private static final double CORE_INCREASE = CORE_HEALTH / 10.0;
    private static final int LIVE_ENEMY_LIMIT = 100;
    private static final int COINS_PER_POINT = 2;

    public record DefenceArea(int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ) {
        static DefenceArea around(Cell center, int radius) {
            return new DefenceArea((center.x() - radius) >> 4, (center.x() + radius) >> 4,
                    (center.z() - radius) >> 4, (center.z() + radius) >> 4);
        }

        public boolean fullyLoaded(BiPredicate<Integer, Integer> loaded) {
            for (int x = minChunkX; x <= maxChunkX; x++) {
                for (int z = minChunkZ; z <= maxChunkZ; z++) {
                    if (!loaded.test(x, z)) return false;
                }
            }
            return true;
        }
    }

    public enum Stage { PREPARATION, BATTLE, REWARD, DEFEAT, RETURNING }
    public enum Admission { PREPARING, DEFENDER, OBSERVER, WAITING, VOTER, DEFEATED, RETURNING, VICTOR }
    public record History(int defeats, int bestClearedWave, long lastEarned, int lastBosses,
                          Set<Integer> bossVictories, long researchPoints) {
        private static final int FIRST_BOSS_POINTS = 2;
        private static final int GUARANTEED_POINTS = 1;

        public History {
            bossVictories = Set.copyOf(bossVictories);
        }

        public History(int defeats, int bestClearedWave) {
            this(defeats, bestClearedWave, 0);
        }

        public History(int defeats, int bestClearedWave, long lastEarned) {
            this(defeats, bestClearedWave, lastEarned, 0, Set.of(), 0);
        }

        History lost(View battle, int bosses) {
            return new History(defeats + 1, Math.max(bestClearedWave, battle.wave.number() - 1),
                    battle.assets.earned(), bosses, bossVictories, researchPoints + GUARANTEED_POINTS);
        }

        History extraPoints(long points) {
            if (points == 0) return this;
            return new History(defeats, bestClearedWave, lastEarned, lastBosses, bossVictories, researchPoints + points);
        }

        History cleared(Wave wave) {
            int best = Math.max(bestClearedWave, wave.number());
            if (!wave.hasBoss() || bossVictories.contains(wave.number())) {
                return new History(defeats, best, lastEarned, lastBosses, bossVictories, researchPoints);
            }
            var victories = new HashSet<>(bossVictories);
            victories.add(wave.number());
            return new History(defeats, best, lastEarned, lastBosses, victories, researchPoints + FIRST_BOSS_POINTS);
        }
    }
    public record Revival(long battle, boolean rollback, long sequence) {
        public static final Revival NONE = new Revival(NO_BATTLE, false, 0);

        boolean includesDeath(Revival death) {
            return sequence > death.sequence || sequence == death.sequence && battle >= death.battle;
        }

        boolean covers(Revival pending) {
            return includesDeath(pending) && (sequence > pending.sequence || !rollback || pending.rollback);
        }

        public Revival afterRollback() {
            return new Revival(battle, true, sequence);
        }
    }

    public record LossReceipt(int settled, long battle, int relocated, boolean waiting) {}

    public record Observation(Revival event, int defeats, boolean fallen, LossReceipt receipt) {
        public Observation(Revival event, int defeats, boolean fallen) {
            this(event, defeats, fallen, new LossReceipt(defeats, NO_BATTLE, 0, false));
        }

        public boolean lost(History history) {
            return event.battle != NO_BATTLE && defeats < history.defeats && !(fallen && event.rollback);
        }

        public boolean canClaimItems(History history, boolean recoveredBeforePlacement) {
            if (fallen || receipt.waiting) return false;
            return event.battle == NO_BATTLE ? recoveredBeforePlacement : defeats == history.defeats;
        }

        boolean returned(int previousDefeats, Revival expected) {
            return defeats == previousDefeats && !fallen && event.covers(expected);
        }
    }
    public enum Outcome { UNDECIDED, DEFEAT, VICTORY }
    public enum ObserverLoss { NONE, DISCARD, RESPAWN, RECOVER_BEFORE_CORE }
    public enum ObserverMode { INACTIVE, WATCH, REPLAY }

    public record ObserverOutcome(int defeat, boolean fallen, Revival lastReturn, int sequence, long battle,
                                  int lossesBeforeDeath) {
        ObserverLoss apply(Observation player) {
            if (fallen) return ObserverLoss.RESPAWN;
            if (lastReturn.equals(Revival.NONE)) return ObserverLoss.DISCARD;
            // A receipt predating a new death cannot close its return, even in a replay of the same battle.
            if (player.receipt.settled > lossesBeforeDeath
                    && lastReturn.battle <= player.receipt.battle && player.receipt.battle < battle) {
                return ObserverLoss.DISCARD;
            }
            return player.returned(defeat - 1, lastReturn) ? ObserverLoss.DISCARD : ObserverLoss.RESPAWN;
        }
    }

    public record View(Cell center, double health, Wave wave, int ticksLeft, Stage stage,
                       Set<UUID> defenders, Set<UUID> fallen, int deployed,
                       Map<UUID, Long> lastCoreHits, WaveRewards rewards, BaseAssets assets, Map<UUID, Revival> revivals,
                       Map<UUID, Wave.Rank> enemyRanks, Set<Technology> learned) {
        public View(Cell center, double health, Wave wave, int ticksLeft, Stage stage, Set<UUID> defenders,
                    Set<UUID> fallen, int deployed, Map<UUID, Long> hits, WaveRewards rewards, BaseAssets assets,
                    Map<UUID, Revival> revivals) {
            this(center, health, wave, ticksLeft, stage, defenders, fallen, deployed, hits, rewards, assets, revivals,
                    Map.of(), Set.of());
        }

        public View(Cell center, double health, Wave wave, int ticksLeft, Stage stage, Set<UUID> defenders,
                    Set<UUID> fallen, int deployed, Map<UUID, Long> hits, WaveRewards rewards, BaseAssets assets) {
            this(center, health, wave, ticksLeft, stage, defenders, fallen, deployed, hits, rewards, assets, Map.of());
        }

        public View {
            learned = Set.copyOf(learned);
            defenders = Set.copyOf(defenders);
            fallen = Set.copyOf(fallen);
            lastCoreHits = Map.copyOf(lastCoreHits);
            enemyRanks = Map.copyOf(enemyRanks);
            if (!java.util.Collections.disjoint(fallen, revivals.keySet())) {
                revivals = new HashMap<>(revivals);
                revivals.keySet().removeAll(fallen);
            }
            revivals = Map.copyOf(revivals);
            if (stage == Stage.BATTLE && (health <= 0 || fallen.containsAll(defenders))) {
                health = 0;
                rewards = WaveRewards.NONE;
            }
        }

        public boolean defeatPending() {
            return stage == Stage.BATTLE && health == 0;
        }

        public boolean awaitingPortal() {
            return stage == Stage.REWARD && ticksLeft == 0;
        }

        public Admission admission(UUID id) {
            if (revivals.containsKey(id)) return Admission.RETURNING;
            return switch (stage) {
                case PREPARATION -> Admission.PREPARING;
                case BATTLE -> !defenders.contains(id) ? Admission.WAITING
                        : fallen.contains(id) ? Admission.OBSERVER : Admission.DEFENDER;
                case RETURNING -> defenders.contains(id) ? Admission.VICTOR : Admission.WAITING;
                case REWARD -> !defenders.contains(id) ? Admission.WAITING
                        : awaitingPortal() ? Admission.VICTOR : Admission.VOTER;
                case DEFEAT -> Admission.DEFEATED;
            };
        }

        public boolean watchOnly(UUID id) {
            return revivals.containsKey(id) || stage == Stage.BATTLE && (defeatPending() || !livingDefender(id));
        }

        public boolean livingDefender(UUID id) {
            return defenders.contains(id) && !fallen.contains(id);
        }

        private View combat(double health, Set<UUID> fallen, int deployed, Map<UUID, Long> hits) {
            return new View(center, health, wave, 0, Stage.BATTLE, defenders, fallen, deployed, hits,
                    rewards, assets, revivals, enemyRanks, learned);
        }

        private View withRevivals(Map<UUID, Revival> pending) {
            return new View(center, health, wave, ticksLeft, stage, defenders, fallen, deployed, lastCoreHits,
                    rewards, assets, pending, enemyRanks, learned);
        }

        private View withCore(double health, BaseAssets assets) {
            return new View(center, health, wave, ticksLeft, stage, defenders, fallen, deployed, lastCoreHits,
                    rewards, assets, revivals, enemyRanks, learned);
        }

        private View withTechnologies(Set<Technology> technologies) {
            if (learned.equals(technologies)) return this;
            boolean stronger = technologies.contains(Technology.STRONG_SHELL) && !learned.contains(Technology.STRONG_SHELL);
            double next = stronger && !defeatPending() ? health + CORE_INCREASE : health;
            return new View(center, next, wave, ticksLeft, stage, defenders, fallen, deployed, lastCoreHits,
                    rewards, assets, revivals, enemyRanks, technologies);
        }

        public Set<UUID> enemies() {
            return lastCoreHits.keySet();
        }

        public boolean canAttackCore(UUID enemy, UUID target) {
            return stage == Stage.BATTLE && !defeatPending() && enemies().contains(enemy)
                    && (target == null || !livingDefender(target));
        }

        public double maxHealth() {
            int shell = learned.contains(Technology.STRONG_SHELL) ? 1 : 0;
            return CORE_HEALTH + (shell + (long) rewards.count(WaveRewards.Bonus.CORE)) * CORE_INCREASE;
        }

        public int repairPrice() {
            return CoreRepair.price(CoreRepair.PRICE, rewards.count(WaveRewards.Bonus.DISCOUNT));
        }

        private int reserve() {
            return wave.count() - deployed;
        }

        public int remaining() {
            return reserve() + enemies().size();
        }

        private View admitEnemy(UUID enemy, Wave.Rank rank) {
            var hits = new HashMap<>(lastCoreHits);
            hits.put(enemy, CoreAttack.NEVER_HIT);
            var ranks = new HashMap<>(enemyRanks);
            ranks.put(enemy, rank);
            return new View(center, health, wave, 0, Stage.BATTLE, defenders, fallen, deployed + 1, hits,
                    rewards, assets, revivals, ranks, learned);
        }

        private View payForDeath(UUID enemy, Wave.Rank rank, int coinsPerPoint) {
            var hits = new HashMap<>(lastCoreHits);
            hits.remove(enemy);
            var ranks = new HashMap<>(enemyRanks);
            ranks.remove(enemy);
            var paid = assets.earn((long) rank.cost() * coinsPerPoint);
            return new View(center, health, wave, 0, Stage.BATTLE, defenders, fallen, deployed, hits,
                    rewards, paid, revivals, ranks, learned);
        }

        public DefenceArea defenceArea() {
            return DefenceArea.around(center, DEFENCE_RADIUS);
        }

        public static View preparation(Cell center, double health, Wave wave) {
            return new View(center, health, wave, wave.preparationTicks(), Stage.PREPARATION, Set.of(), Set.of(), 0, Map.of(), WaveRewards.NONE, BaseAssets.EMPTY);
        }
    }

    public enum Dimension { OVERWORLD, NETHER, END, MINING, OTHER }

    public record Target(Cell center, Cell clicked) {}

    public enum Placement { PREVIEW, NEED_PREVIEW, LOADING, PLACED, ALREADY_PLACED, WRONG_WORLD, UNSUITABLE, REWARD_PENDING }

    public interface Site {
        boolean freeAndSupported(Cell pos);
        boolean install(List<Cell> parts);
    }

    private final Wave.Planner planner;
    private final Breach breach = new Breach();
    private final MiningRings rings = new MiningRings();
    private View current;
    private GolemCombat golem;
    private Builder builder;
    private boolean paused;
    private boolean pauseAfterFall;
    private boolean deploying;
    private final Set<UUID> offlineDefenders = new HashSet<>();
    private final Set<UUID> siegeMembers = new HashSet<>();
    private final Map<UUID, Long> inventoryLosses = new HashMap<>();
    private final Map<UUID, Long> receiptsOnPause = new HashMap<>();
    private final Map<UUID, Long> admissionResets = new HashMap<>();
    private View lastDefeat;
    private final Map<UUID, StorageAccess> storage = new HashMap<>();
    private final Map<Cell, AutoDrill> machines = new LinkedHashMap<>();
    private final Map<Cell, Weapon> weapons = new LinkedHashMap<>();
    private final Pusher pushers = new Pusher();
    private final List<Projectile> projectiles = new ArrayList<>();
    private long weaponTick = -1;
    private final Set<Cell> dismantlingWeapons = new HashSet<>();
    private final Set<Cell> dismantling = new HashSet<>();
    private final Purchases purchases = new Purchases();
    private final Map<UUID, Offer> repairs = new HashMap<>();
    private final Set<UUID> ready = new HashSet<>();
    private final Map<UUID, Long> recallsUsed = new HashMap<>();
    private final Set<UUID> recalling = new HashSet<>();
    private final Set<UUID> pendingReturns = new HashSet<>();
    private final Set<UUID> reviving = new HashSet<>();
    private final Map<UUID, Revival> completedRevivals = new HashMap<>();
    private final Map<UUID, Integer> returnDefeats = new HashMap<>();
    private final Map<UUID, ObserverOutcome> observerOutcomes = new HashMap<>();
    private final Map<UUID, Integer> lossesBeforeDeath = new HashMap<>();
    private PermanentRewards permanent = PermanentRewards.NONE;
    private Research research = Research.NONE;
    private final Set<Integer> defeatedBosses = new HashSet<>();
    private List<Participant> bossWitnessesDuringVolley;
    private History history = new History(0, 0);
    private Expeditions expeditions = new Expeditions(null, Map.of());
    private long battleId = FIRST_BATTLE;

    public Siege(Wave.Planner planner) {
        this.planner = planner;
    }

    public Siege(Wave.Planner planner, View saved) {
        this(planner, saved, FIRST_BATTLE);
    }

    public Siege(Wave.Planner planner, View saved, long battleId) {
        this(planner, saved, battleId, new History(0, 0), Set.of());
    }

    public Siege(Wave.Planner planner, View saved, long battleId, History history, Set<UUID> awaitingReturn) {
        this(planner, saved, battleId, history, awaitingReturn, Map.of());
        awaitingReturn.forEach(id -> returnDefeats.put(id, history.defeats));
    }

    public Siege(Wave.Planner planner, View saved, long battleId, History history, Set<UUID> awaitingReturn,
                 Map<UUID, Integer> returns) {
        this(planner);
        pendingReturns.addAll(awaitingReturn);
        if (saved != null && saved.stage == Stage.DEFEAT) {
            lastDefeat = saved;
            rememberObservers(saved, history.defeats, battleId - 1);
        } else if (saved != null) {
            current = saved;
            siegeMembers.addAll(saved.defenders);
        }
        returnDefeats.putAll(returns);
        this.battleId = battleId;
        this.history = history;
    }

    public static boolean canSetSpawn(Dimension dimension) {
        return dimension != Dimension.MINING;
    }

    public static <T> boolean pickUp(Bag.Cargo cargo, Bag.Owner<T> owner, Bag.Pickup<T> drop) {
        int before = drop.count();
        if (before == 0) return false;
        if (cargo == Bag.Cargo.MINERAL) {
            var active = drop.active();
            for (int slot = 0; slot < drop.slots(); slot++) {
                var session = openBag(owner, slot).orElse(null);
                if (session == null || session.open().bag().kind() != Bag.Kind.MINERS_BAG) continue;
                // A later click in the same menu must not overwrite newly collected items.
                if (active != null && active.source() == session.source() && active.valid()) session = active;
                drop.pack(session);
                if (drop.count() == 0) return true;
            }
        }
        boolean accepted = drop.addToInventory();
        int after = drop.count();
        if (after > 0 && after < before) drop.showRemainder();
        return accepted || after < before;
    }

    public static CreativeTransfer creativeTransfers() {
        return new CreativeTransfer();
    }

    public static <T> boolean canCarry(Artifacts.Inventory<T> player, T incoming, int replacedSlot) {
        return Artifacts.accepts(player, incoming, replacedSlot);
    }

    public static <T> Artifacts.Return returnInputs(Artifacts.Inventory<T> inventory, List<T> inputs,
                                                    Artifacts.Space<T> space, Runnable transfer) {
        if (!Artifacts.accepts(inventory, Map.of(), inputs)) return Artifacts.Return.CONFLICT;
        if (!space.fits(inventory, inputs)) return Artifacts.Return.NO_SPACE;
        transfer.run();
        return Artifacts.Return.MOVED;
    }

    public static <T> Artifacts artifacts(Artifacts.Inventory<T> player) {
        return Artifacts.carried(player);
    }

    public MiningRings.Bonus mining(UUID player, Artifacts worn) {
        return rings.bonus(player, worn);
    }

    public void mined(UUID player, Artifacts worn, int blocks) {
        if (!paused) rings.mined(player, worn, blocks);
    }

    public void advanceMining(int ticks) {
        if (!paused) rings.advance(ticks);
    }

    public static <T> Optional<Bag.Session<T>> openBag(Bag.Owner<T> owner, int held) {
        var source = owner.item(held);
        var bag = owner.bag(source);
        if (bag == null) return Optional.empty();
        return Optional.of(new Bag.Session<>(bag.open(held), owner, source));
    }

    public static <T> Optional<T> upgradeGear(List<T> ingredients, GearRarity.Crafting<T> table) {
        if (ingredients.size() != 2) return Optional.empty();
        int index = table.rarity(ingredients.getFirst()) == null ? 1 : 0;
        var original = ingredients.get(index);
        var material = ingredients.get(1 - index);
        var level = table.rarity(original);
        if (level == null || table.rarity(material) != null) return Optional.empty();
        return level.upgrade(table.id(material)).map(rarity -> {
            var result = table.copy(original);
            table.setRarity(result, rarity);
            return result;
        });
    }

    public Optional<HandDrill.Pass> drill(Participant miner, HandDrill tool, Cell center,
                                          HandDrill.Axis axis, HandDrill.World world) {
        if (!miner.alive() || miner.spectator() || miner.awaitingMineReturn()) return Optional.empty();
        return tool.start(center, axis, world, cell -> !paused && !watchOnly(miner.id())
                && !mustLeaveMine(miner.dimension(), true)
                && (miner.dimension() != Dimension.OVERWORLD || canRemoveOrMove(cell)));
    }

    public LavaCooler cool(Participant player, LavaCooler tool, Cell pos, LavaCooler.World world) {
        if (paused || !canPrepare(player) || player.dimension() == Dimension.OVERWORLD && !canRemoveOrMove(pos)) {
            return tool;
        }
        return tool.use(pos, world);
    }

    public Optional<Jetpack.Thrust> thrust(Participant player, Jetpack chest, boolean jumping, boolean airborne) {
        if (paused || !canPrepare(player) || chest == null || !jumping || !airborne || chest.remaining() == 0) {
            return Optional.empty();
        }
        return Optional.of(chest.fire());
    }

    public Optional<Jetpack> recharge(Participant player, Jetpack chest, boolean supported, boolean transferring) {
        if (paused || !canPrepare(player) || chest == null || !supported || transferring || chest.spent() == 0) {
            return Optional.empty();
        }
        return Optional.of(chest.recharge());
    }

    public Expeditions expeditions() {
        return expeditions;
    }

    public void restoreExpeditions(Expeditions saved) {
        expeditions = saved;
    }

    public boolean canStayInMine(long generation) {
        return !expeditions.changing() && expeditions.generation() == generation
                && (current == null || current.stage == Stage.PREPARATION && current.ticksLeft > 0);
    }

    public boolean mustLeaveMine(Dimension dimension, boolean alive) {
        return alive && dimension == Dimension.MINING && !canStayInMine(expeditions.generation());
    }

    public record Recall(long battle, Cell core, long used, int limit) {
        public long remaining() { return Math.max(0, limit - used); }
    }

    public Optional<Recall> recall(Participant player) {
        if (!preparationOpen() || !canPrepare(player) || !current.learned.contains(Technology.RETURN)) {
            return Optional.empty();
        }
        int limit = current.learned.contains(Technology.QUICK_RETURN) ? 2 : 1;
        return Optional.of(new Recall(battleId, current.center, recallsUsed.getOrDefault(player.id(), 0L), limit));
    }

    public Optional<ReturnPoint> returnToCore(Participant player, long battle, long used,
                                             Function<ReturnPoint, ReturnPoint.Landing> inspect,
                                             Predicate<ReturnPoint> teleport) {
        var request = recall(player);
        if (request.isEmpty()) return Optional.empty();
        var trip = request.get();
        var id = player.id();
        if (battle != trip.battle || used != trip.used || trip.remaining() == 0 || !recalling.add(id)) {
            return Optional.empty();
        }
        try {
            var target = ReturnPoint.near(Dimension.OVERWORLD, trip.core,
                    point -> !point.feet().isPartOfCore(trip.core) && inspect.apply(point).possible());
            if (target == null || !inspect.apply(target).ready() || !recall(player).equals(request)
                    || !teleport.test(target)) return Optional.empty();
            if (battle == battleId && current != null && current.stage == Stage.PREPARATION) {
                recallsUsed.put(id, used + 1);
            }
            if (player.dimension() == Dimension.MINING) expeditions.forgetEntrance(id);
            return Optional.of(target);
        } finally {
            recalling.remove(id);
        }
    }

    public Map<UUID, Long> recallsUsed() {
        return Map.copyOf(recallsUsed);
    }

    public void restoreRecalls(Map<UUID, Long> used) {
        if (current == null || current.stage != Stage.PREPARATION) return;
        used.forEach((id, count) -> {
            if (count > 0) recallsUsed.put(id, count);
        });
    }

    public boolean leaveMine(UUID id, Cell shared, Function<ReturnPoint, ReturnPoint.Landing> inspect,
                             Function<Cell, ReturnPoint.Surface> surface, Predicate<ReturnPoint> teleport) {
        var generation = expeditions;
        var phase = current == null ? null : current.stage;
        if (!travelStillValid(id, generation, phase)) return false;
        var gate = expeditions.entrances().getOrDefault(id, shared);
        var target = ReturnPoint.required(gate, shared, ReturnPoint.Route.MINE_EXIT, inspect, surface,
                () -> travelStillValid(id, generation, phase));
        if (target == null || target.dimension() != Dimension.OVERWORLD || !inspect.apply(target).ready()
                || !travelStillValid(id, generation, phase) || !teleport.test(target)) return false;
        generation.forgetEntrance(id);
        return true;
    }

    public void miningColumnChanged(int x, int z, Supplier<DrillRelocation.Surface> current) {
        expeditions.drills.changed(x, z, current);
    }

    public boolean renewMine(Set<UUID> present, List<? extends Expeditions.Connection> online,
                             LongFunction<MiningPortals.Platform> prepare) {
        if (!expeditions.changing()) return false;
        if (!present.isEmpty()) {
            expeditions.drills.interrupted();
            return false;
        }
        for (var player : online) {
            if (player.dimension() != Dimension.MINING) continue;
            expeditions.drills.interrupted();
            if (paused || !player.dead() || !player.removed()) return false;
            // The connection still ticks until the player requests vanilla respawn.
            player.bind(Dimension.OVERWORLD);
            if (player.dimension() != Dimension.OVERWORLD) return false;
        }
        if (paused) return false;
        long next = expeditions.next();
        var platform = prepare.apply(next);
        if (platform == null || !MiningPortals.repair(platform.exit(), platform.site())) return false;
        if (!expeditions.drills.transfer(machines, platform)) return false;
        expeditions = new Expeditions(next, next, platform.exit(), expeditions.entrances());
        return true;
    }

    public Expeditions.Result useGate(UUID id, Dimension from, Cell gate, Expeditions.Travel travel) {
        var generation = expeditions;
        var phase = current == null ? null : current.stage;
        return generation.use(id, from, gate, travel, () -> travelStillValid(id, generation, phase)
                && canStayInMine(generation.generation()));
    }

    private boolean travelStillValid(UUID id, Expeditions generation, Stage phase) {
        return !paused && !pendingReturns.contains(id) && generation == expeditions
                && (current == null || !current.fallen.contains(id) && !current.revivals.containsKey(id))
                && phase == (current == null ? null : current.stage);
    }

    public Set<UUID> pendingReturns() {
        return Set.copyOf(pendingReturns);
    }

    public Set<UUID> siegeMembers() {
        return Set.copyOf(siegeMembers);
    }

    public Map<UUID, Long> inventoryLosses() {
        return Map.copyOf(inventoryLosses);
    }

    public Map<UUID, Long> receiptsOnPause() {
        return Map.copyOf(receiptsOnPause);
    }

    public void restoreInventoryLosses(Set<UUID> members, Map<UUID, Long> losses, Map<UUID, Long> receipts) {
        if (current != null) siegeMembers.addAll(members);
        inventoryLosses.putAll(losses);
        receiptsOnPause.putAll(receipts);
    }

    public record InventoryLoss(long sequence, boolean discard, boolean worldChanged) {}

    public boolean losingInventory(UUID id) {
        return current != null && current.defeatPending() && siegeMembers.contains(id);
    }

    public InventoryLoss reconcileInventoryLoss(UUID id, long received, long atFall, Observation player,
                                                HeartGrant grant) {
        boolean thisSiege = grant.admitted && !clearPreviousHearts(grant.afterDefeats);
        boolean admitted = thisSiege && siegeMembers.add(id);
        long recorded = inventoryLosses.getOrDefault(id, 0L);
        // A grant in this siege can already account for a missing loss in an earlier one.
        long last = thisSiege ? Math.max(recorded, grant.atGrant) : recorded;
        // The fall and the heart can both prove the same participation missing from the world.
        long beforeLoss = player.lost(history) ? atFall : -1;
        if (grant.admitted && grant.afterDefeats < history.defeats) {
            beforeLoss = Math.max(beforeLoss, grant.atGrant);
        }
        if (beforeLoss >= last) last = beforeLoss + 1;
        if (last > recorded) inventoryLosses.put(id, last);
        boolean changed = admitted || last > recorded;
        boolean pending = losingInventory(id);
        long due = pending ? last + 1 : last;
        if (received <= due) return new InventoryLoss(due, received < due, changed);
        // A second player's saved fall can still end a paused battle without a replay.
        boolean pausedBattle = paused && current.stage == Stage.BATTLE && siegeMembers.contains(id);
        boolean deferred = pausedBattle && received > receiptsOnPause.getOrDefault(id, 0L);
        if (deferred) receiptsOnPause.put(id, received);
        long prior = pending || pausedBattle ? received - 1 : received;
        if (prior > last) inventoryLosses.put(id, prior);
        return new InventoryLoss(received, false, changed || deferred || prior > last);
    }

    public boolean watchOnly(UUID id) {
        return pendingReturns.contains(id) || current != null && current.watchOnly(id);
    }

    public boolean awaitingSafeReturn(UUID id) {
        return pendingReturns.contains(id);
    }

    public Map<UUID, Integer> returnDefeats() {
        return Map.copyOf(returnDefeats);
    }

    private void rememberObservers(View loss, int defeat, long lostBattle) {
        var affected = new HashSet<>(loss.defenders);
        affected.addAll(completedRevivals.keySet());
        affected.addAll(loss.revivals.keySet());
        for (var id : affected) {
            var lastReturn = loss.revivals.getOrDefault(id, completedRevivals.getOrDefault(id, Revival.NONE));
            int sequence = Math.max(defeat, lossSequence(id) + 1);
            observerOutcomes.put(id, new ObserverOutcome(defeat, loss.fallen.contains(id), lastReturn,
                    sequence, lostBattle, lossesBeforeDeath.getOrDefault(id, 0)));
        }
        lossesBeforeDeath.clear();
    }

    // A replay can reuse the world's defeat number. A new death must follow all
    // outcomes the player has already received, even if the player file lags next time.
    public int lossSequence(UUID id) {
        var previous = observerOutcomes.get(id);
        int last = previous == null ? history.defeats : Math.max(history.defeats, previous.sequence);
        last = Math.max(last, returnDefeats.getOrDefault(id, 0));
        return Math.max(last, lossesBeforeDeath.getOrDefault(id, 0));
    }

    public int settledLosses(UUID id, Observation player) {
        return Math.max(player.receipt.settled, lossSequence(id));
    }

    public long settledBattle(UUID id) {
        var outcome = observerOutcomes.get(id);
        return outcome == null ? NO_BATTLE : outcome.battle;
    }

    public long legacyLossBattle(UUID id, Observation player) {
        // A pre-upgrade player save can be ahead of the world by the outcome of this battle.
        if (player.receipt.settled <= lossSequence(id)) return NO_BATTLE;
        // The last world save can predate placement of the core itself.
        if (current == null) return battleId;
        if (current.stage == Stage.BATTLE && current.defenders.contains(id)) return battleId;
        if (current.stage == Stage.PREPARATION && current.wave.number() == 1) return battleId;
        return Math.max(FIRST_BATTLE, battleId - 1);
    }

    public void beginObservation(UUID id, Observation player) {
        recordPriorLosses(id, Math.max(player.receipt.settled, player.receipt.relocated));
    }

    public void recordPriorLosses(UUID id, int received) {
        if (received > lossSequence(id)) lossesBeforeDeath.put(id, received);
    }

    public Map<UUID, Integer> lossesBeforeDeath() {
        return Map.copyOf(lossesBeforeDeath);
    }

    public Map<UUID, ObserverOutcome> observerOutcomes() {
        return Map.copyOf(observerOutcomes);
    }

    public void restoreObserverOutcomes(Map<UUID, ObserverOutcome> saved) {
        observerOutcomes.putAll(saved);
        // Early format 5 also recorded a conditional observer return as mandatory.
        if (lastDefeat != null) saved.forEach((id, outcome) -> {
            if (outcome.battle == NO_BATTLE && outcome.defeat == history.defeats
                    && !lastDefeat.defenders.contains(id)) returnDefeats.remove(id, outcome.sequence);
        });
    }

    private boolean returnOutsideSiege(UUID id, Observation player) {
        return player.fallen && player.event.rollback
                && (!siegeMembers.contains(id) || player.defeats != history.defeats);
    }

    public ObserverLoss observerLoss(UUID id, Observation saved) {
        // A logout can save the fall before the world records it. Only settlement
        // clears the player's observation, so an outstanding fall still needs a respawn.
        if (saved.fallen && saved.lost(history)) return ObserverLoss.RESPAWN;
        if ((saved.fallen && current == null) || returnOutsideSiege(id, saved)) {
            return ObserverLoss.RECOVER_BEFORE_CORE;
        }
        var outcome = observerOutcomes.get(id);
        if (outcome != null && outcome.sequence > saved.receipt.settled) return outcome.apply(saved);
        return saved.lost(history) ? ObserverLoss.DISCARD : ObserverLoss.NONE;
    }

    public boolean reconcileReturn(UUID id, Observation player) {
        boolean updated = recoverOutcome(id, player);
        var loss = observerLoss(id, player);
        // Only last-wave defenders always need a return. For earlier observers the
        // player's own receipt determines whether the victory was already delivered.
        if (player.receipt.waiting || player.receipt.relocated < returnDefeats.getOrDefault(id, 0)
                || loss == ObserverLoss.RESPAWN || loss == ObserverLoss.RECOVER_BEFORE_CORE) {
            return pendingReturns.add(id) || updated;
        }
        if (!pendingReturns.remove(id)) return updated;
        expeditions.forgetEntrance(id);
        return true;
    }

    private boolean recoverOutcome(UUID id, Observation player) {
        var known = observerOutcomes.get(id);
        var receipt = player.receipt;
        // A replayed victory can leave the next loss with the previous loss number.
        boolean laterBattle = known != null && receipt.battle != NO_BATTLE && known.battle > receipt.battle
                && known.sequence <= receipt.settled;
        boolean missedFall = player.fallen && player.lost(history)
                && (known == null || known.defeat <= player.defeats + 1);
        if (!laterBattle && !missedFall) return false;
        int defeat = missedFall ? player.defeats + 1 : known.defeat;
        boolean sameDefeat = known != null && known.defeat == defeat;
        int sequence = Math.max(receipt.settled + 1, sameDefeat ? known.sequence : defeat);
        var event = sameDefeat ? known.lastReturn : Revival.NONE;
        if (missedFall && !event.includesDeath(player.event)) event = player.event;
        long lostBattle = sameDefeat ? known.battle : NO_BATTLE;
        boolean fell = sameDefeat && known.fallen || missedFall && player.event.battle == lostBattle;
        int prior = sameDefeat ? known.lossesBeforeDeath : 0;
        if (missedFall) prior = Math.max(prior, receipt.settled);
        var recovered = new ObserverOutcome(defeat, fell, event, sequence, lostBattle, prior);
        if (recovered.equals(known)) return false;
        observerOutcomes.put(id, recovered);
        if (sameDefeat) returnDefeats.replace(id, known.sequence, sequence);
        return true;
    }

    public int returnReceipt(UUID id, Observation player) {
        return Math.max(player.receipt.settled, returnDefeats.getOrDefault(id, 0));
    }

    public enum MineLogin { STAY, RETURN_TO_ENTRY, RETURN_AFTER_DEFEAT }

    public MineLogin resumeMine(UUID id, long generation, Cell savedEntrance) {
        if (pendingReturns.contains(id)) return MineLogin.RETURN_AFTER_DEFEAT;
        if (savedEntrance != null) expeditions.restoreEntrance(id, savedEntrance);
        if (expeditions.exit() != null && canStayInMine(generation) && expeditions.entrances().containsKey(id)) {
            return MineLogin.STAY;
        }
        return MineLogin.RETURN_TO_ENTRY;
    }

    public boolean returnAfterDefeat(UUID id, ReturnPoint personal, Cell shared,
                                     Function<ReturnPoint, ReturnPoint.Landing> inspect,
                                     Supplier<ReturnPoint> fallback, Predicate<ReturnPoint> teleport) {
        if (paused || !pendingReturns.contains(id) || observing(id)) return false;
        var point = ReturnPoint.choose(personal, shared, p -> inspect.apply(p).possible(), fallback);
        if (point == null || !inspect.apply(point).ready() || !teleport.test(point)) return false;
        pendingReturns.remove(id);
        expeditions.forgetEntrance(id);
        return true;
    }

    public boolean clearPreviousHearts(int awardedAfterDefeats) {
        return current == null || awardedAfterDefeats != history.defeats;
    }

    public boolean beforeHeartSiege(HeartGrant grant) {
        return grant.afterDefeats > history.defeats || current == null && grant.afterDefeats == history.defeats;
    }

    public Map<UUID, Long> admissionResets() {
        return Map.copyOf(admissionResets);
    }

    public void restoreAdmissionResets(Map<UUID, Long> saved) {
        admissionResets.putAll(saved);
        // Early format 24 could attach a spectator's recovery to another team's battle.
        if (current == null || saved.isEmpty()) return;
        var pending = new HashMap<>(current.revivals);
        for (var id : saved.keySet()) {
            if (siegeMembers.contains(id)) continue;
            if (pending.getOrDefault(id, Revival.NONE).rollback) pending.remove(id);
            if (completedRevivals.getOrDefault(id, Revival.NONE).rollback) completedRevivals.remove(id);
        }
        if (pending.size() != current.revivals.size()) current = current.withRevivals(pending);
    }

    public record AdmissionReset(long sequence, boolean clear, boolean worldChanged, boolean settleReturn) {}

    public AdmissionReset reconcileAdmission(UUID id, long received, HeartGrant grant, Observation player) {
        long last = admissionResets.getOrDefault(id, 0L);
        // A world saved first must still reject the old admission after a new core has been placed.
        if (last > received) return new AdmissionReset(last, true, false, false);
        boolean oldReturn = current == null && player.defeats >= history.defeats
                && !player.fallen && !player.event.equals(Revival.NONE);
        boolean clear = oldReturn || beforeHeartSiege(grant) && (grant.admitted || grant.credited > 0);
        long next = clear ? received + 1 : received;
        if (next > last) admissionResets.put(id, next);
        if (received > 0 && !grant.admitted && player.event.rollback && !player.fallen) {
            // Early format 24 could attach the completed transfer to another team's defeat.
            // A real member's inventory loss is accounted for separately.
            var outcome = observerOutcomes.get(id);
            if (outcome != null && outcome.defeat == player.defeats + 1 && outcome.lastReturn.equals(player.event)) {
                boolean settled = !outcome.fallen && returnDefeats.getOrDefault(id, 0) < outcome.sequence;
                return new AdmissionReset(next, clear || settled, next > last, settled);
            }
            if (!siegeMembers.contains(id)) clear = true;
        }
        return new AdmissionReset(next, clear, next > last, false);
    }

    public record HeartGrant(int afterDefeats, double credited, boolean admitted, long atGrant) {
        public HeartGrant including(double extra) {
            return new HeartGrant(afterDefeats, Math.max(credited, extra), admitted, atGrant);
        }
    }

    public record HeartChange(WaveRewards.Health health, HeartGrant grant) {}

    public Optional<HeartChange> applyHearts(UUID id, HeartGrant saved, double health, double previous,
                                             double equipped, boolean alive) {
        // A legacy modifier alone proves a health increase, but not admission.
        var known = saved.including(previous);
        double credited = clearPreviousHearts(saved.afterDefeats) ? previous : known.credited;
        return applyHearts(id, health, credited, equipped, alive).map(next -> {
            if (next.extra() == 0) return new HeartChange(next, known);
            var grant = new HeartGrant(history.defeats, credited, true, inventoryLosses.getOrDefault(id, 0L));
            return new HeartChange(next, grant.including(next.extra()));
        });
    }

    public Optional<WaveRewards.Health> applyHearts(UUID id, double health, double previousExtra,
                                                    double equippedExtra, boolean entityAlive) {
        var rewards = current != null && siegeMembers.contains(id) ? current.rewards : WaveRewards.NONE;
        return rewards.applyHearts(health, previousExtra, equippedExtra, entityAlive)
                .map(next -> observing(id) ? new WaveRewards.Health(OBSERVER_HEALTH, next.extra()) : next);
    }

    public History history() {
        return history;
    }

    public Set<Integer> defeatedBosses() {
        return Set.copyOf(defeatedBosses);
    }

    public void restoreDefeatedBosses(Set<Integer> waves) {
        if (current != null) defeatedBosses.addAll(waves);
    }

    public long battleId() {
        return battleId;
    }

    public boolean expired(long attackId) {
        return attackId != NO_BATTLE && (attackId != battleId || current == null || current.stage != Stage.BATTLE);
    }

    public boolean tracksEnemy(long battle, UUID id) {
        return battle == battleId && current != null && current.stage == Stage.BATTLE && current.enemies().contains(id);
    }

    public boolean canRecoverEnemy(long battle, UUID id) {
        return canDeploy(battle) && current.enemies().contains(id);
    }

    private static List<Cell> coreParts(Cell center) {
        var parts = new ArrayList<Cell>(9);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                parts.add(new Cell(center.x() + x, center.y(), center.z() + z));
            }
        }
        return parts;
    }

    public boolean canRemoveOrMove(Cell pos) {
        return current == null || !pos.isPartOfCore(current.center);
    }

    private boolean canUseWeapon(Participant player, Cell pos) {
        return current != null && !paused && !current.defeatPending() && !watchOnly(player.id())
                && player.alive() && !player.spectator() && player.dimension() == Dimension.OVERWORLD
                && !player.awaitingMineReturn()
                && Construction.inside(current.center, pos) && canRemoveOrMove(pos);
    }

    public boolean installWeapon(Participant player, Cell pos, Weapon.Kind kind, GearRarity rarity,
                                 long tick, BooleanSupplier place) {
        if (!canUseWeapon(player, pos) || weapons.containsKey(pos)) return false;
        var empty = new Weapon(kind, rarity, 0, NO_BATTLE, 0);
        var weapon = current.stage == Stage.BATTLE ? empty.waitUntilReady(battleId, tick) : empty;
        weapons.put(pos, weapon);
        if (place.getAsBoolean()) {
            if (current.stage == Stage.BATTLE && weaponTick < 0) weaponTick = tick;
            return true;
        }
        weapons.remove(pos, weapon);
        return false;
    }

    public Optional<Weapon> weaponAt(Cell pos) { return Optional.ofNullable(weapons.get(pos)); }

    public boolean setBossPriority(Participant player, Cell pos, boolean enabled) {
        var weapon = weapons.get(pos);
        if (weapon == null || weapon.kind() != Weapon.Kind.TURRET || weapon.bossFirst() == enabled
                || !research.learned().contains(Research.Technology.GUIDANCE)
                || dismantlingWeapons.contains(pos) || !canUseWeapon(player, pos)) return false;
        weapons.put(pos, weapon.prioritizeBoss(enabled));
        return true;
    }

    public List<Cell> installedWeapons() { return List.copyOf(weapons.keySet()); }

    public void restoreWeapon(Cell pos, Weapon weapon) {
        if (current == null || !Construction.inside(current.center, pos) || !canRemoveOrMove(pos)
                || weapon.ammo() < 0 || weapon.ammo() > Weapon.CAPACITY
                || weapon.kind() == Weapon.Kind.PUSHER && weapon.ammo() != 0) return;
        if (weapon.bossFirst() && (weapon.kind() != Weapon.Kind.TURRET
                || !research.learned().contains(Research.Technology.GUIDANCE))) weapon = weapon.prioritizeBoss(false);
        weapons.putIfAbsent(pos, weapon);
    }

    public boolean discardUnmatchedWeapon(Cell pos, Weapon.Kind actual) {
        var saved = weapons.get(pos);
        return saved != null && saved.kind() != actual && !dismantlingWeapons.contains(pos)
                && uninstallWeapon(pos, saved);
    }

    private boolean uninstallWeapon(Cell pos, Weapon weapon) {
        if (!weapons.remove(pos, weapon)) return false;
        for (int i = 0; i < projectiles.size(); i++) {
            var flight = projectiles.get(i);
            if (flight.origin().equals(pos)) projectiles.set(i, flight.detached());
        }
        return true;
    }

    public Optional<Weapon.Salvage> removeWeapon(Cell pos, Weapon.Kind actual) {
        var saved = weapons.get(pos);
        if (saved == null || dismantlingWeapons.contains(pos) || !uninstallWeapon(pos, saved)
                || saved.kind() != actual) return Optional.empty();
        return Optional.of(saved.salvage(false));
    }

    public Optional<Weapon.Salvage> dismantleWeapon(Participant player, Cell pos, Weapon.Kind actual,
                                                   boolean creative, BooleanSupplier remove) {
        var weapon = weapons.get(pos);
        if (weapon == null || weapon.kind() != actual || !canUseWeapon(player, pos)
                || !dismantlingWeapons.add(pos)) return Optional.empty();
        try {
            // The block removal callback runs before the player's break is confirmed.
            if (!remove.getAsBoolean() || !uninstallWeapon(pos, weapon)) return Optional.empty();
            return Optional.of(weapon.salvage(!creative));
        } finally {
            dismantlingWeapons.remove(pos);
        }
    }

    public int loadWeapon(Participant player, Cell pos, Weapon.Kind kind, int offered) {
        var weapon = weapons.get(pos);
        if (weapon == null || weapon.kind() != kind || kind == Weapon.Kind.PUSHER || offered <= 0
                || dismantlingWeapons.contains(pos) || !canUseWeapon(player, pos)) return 0;
        return loadAmmo(pos, weapon, offered, false);
    }

    public int feedArrows(Cell pos, int offered, boolean simulate) {
        var weapon = weapons.get(pos);
        if (weapon == null || weapon.kind() != Weapon.Kind.TURRET || offered <= 0
                || !research.learned().contains(Research.Technology.ARROW_FEED)
                || paused || current == null || current.defeatPending() || dismantlingWeapons.contains(pos)) return 0;
        return loadAmmo(pos, weapon, offered, simulate);
    }

    private int loadAmmo(Cell pos, Weapon weapon, int offered, boolean simulate) {
        int accepted = Math.min(offered, Weapon.CAPACITY - weapon.ammo());
        if (!simulate && accepted > 0) weapons.put(pos, weapon.reload(accepted));
        return accepted;
    }

    private Weapon readyWeapon(Cell pos, long tick) {
        if (!canDeploy(battleId) || dismantlingWeapons.contains(pos) || !Construction.inside(current.center, pos)) return null;
        var weapon = weapons.get(pos);
        if (weapon == null || weapon.battle() == battleId && tick < weapon.readyAt()) return null;
        return weapon;
    }

    public boolean pushWeapon(Cell pos, Wave.From face, long tick, Pusher.Field field) {
        var weapon = readyWeapon(pos, tick);
        if (weapon == null || weapon.kind() != Weapon.Kind.PUSHER) return false;
        if (!pushers.activate(pos, face, weapon.pushDistance(), tick, current.enemies(), field)) return false;
        weapons.replace(pos, weapon, weapon.waitUntilReady(battleId, tick));
        weaponTick = tick;
        return true;
    }

    public Map<UUID, Long> pushProtection() { return pushers.protection(); }

    public void restorePushProtection(UUID enemy, long until) {
        if (current != null && current.stage == Stage.BATTLE && !current.defeatPending()
                && current.enemies().contains(enemy) && weaponTick >= 0) {
            pushers.restore(enemy, until, weaponTick);
        }
    }

    public int weaponRange(Weapon weapon) {
        return weapon.range(research.learned().contains(Research.Technology.LONG_SHOT));
    }

    public boolean fireWeapon(Cell pos, long tick, Weapon.Field field) {
        var weapon = readyWeapon(pos, tick);
        if (weapon == null || weapon.ammo() == 0) return false;
        int range = weaponRange(weapon);
        var target = weapon.aim(pos, current.enemies(), current.enemyRanks, field, range);
        if (target == null) return false;
        var fired = weapon.fired(battleId, tick);
        weapons.put(pos, fired);
        weaponTick = tick;
        double damage = damageToEnemy(target.id(), fired.kind().damage);
        projectiles.add(Projectile.launch(battleId, pos, fired, target, range, damage, tick));
        return true;
    }

    public List<Projectile> projectiles() { return List.copyOf(projectiles); }

    public long weaponTick() { return weaponTick; }

    public void restoreWeaponTick(long saved, long worldTime) {
        if (current == null || current.stage != Stage.BATTLE) return;
        // Check readiness against the checkpoint before rebasing pending reloads on an earlier world.
        weapons.replaceAll((cell, weapon) -> weapon.restoreReload(saved, worldTime));
        weaponTick = saved < 0 && worldTime != Long.MAX_VALUE ? worldTime : Math.min(worldTime, saved);
    }

    private boolean advanceReloads(long tick) {
        if (tick <= weaponTick) return false;
        long previous = weaponTick;
        weaponTick = tick;
        if (previous < 0) return false;
        boolean counting = pushers.advance(previous, tick);
        for (var entry : weapons.entrySet()) {
            var weapon = entry.getValue();
            if (weapon.battle() != battleId || weapon.readyAt() <= previous) continue;
            counting = true;
            if (tick > previous + 1) entry.setValue(weapon.resumeReload(previous, tick));
        }
        return counting;
    }

    public void restoreProjectile(Projectile flight) {
        if (current == null || current.stage != Stage.BATTLE || current.defeatPending() || current.remaining() <= 0
                || battleId != flight.battle() || !Construction.inside(current.center, flight.origin())
                || !flight.inFlight(research.learned().contains(Research.Technology.LONG_SHOT))) return;
        var weapon = weapons.get(flight.origin());
        if (weapon == null || weapon.kind() != flight.kind() || flight.age() != 0) flight = flight.detached();
        if (!projectiles.contains(flight)) projectiles.add(flight);
    }

    public boolean advanceProjectiles(long tick, Weapon.Field field) {
        if (!canDeploy(battleId)) return false;
        boolean moved = advanceReloads(tick);
        if (projectiles.isEmpty()) return moved;
        // A hit can synchronously kill the boss and other enemies. Checkpoint only after consuming the shots.
        var witnesses = new ArrayList<Participant>();
        bossWitnessesDuringVolley = witnesses;
        try {
            moved |= moveProjectiles(tick, field);
        } finally {
            bossWitnessesDuringVolley = null;
        }
        if (!witnesses.isEmpty()) reportBoss(witnesses, false, 0);
        return moved;
    }

    private boolean moveProjectiles(long tick, Weapon.Field field) {
        boolean moved = false;
        var flights = projectiles.listIterator();
        while (flights.hasNext() && current.remaining() > 0) {
            var flight = flights.next();
            if (flight.lastTick() >= tick) continue;
            var next = flight.step(tick, current.enemies(), field);
            if (next == null) flights.remove();
            else flights.set(next);
            moved = true;
        }
        return moved;
    }

    private boolean canUseCore(Participant player, Cell part) {
        if (paused || current == null || canRemoveOrMove(part) || current.health <= 0 || current.defeatPending()) return false;
        if (!player.alive() || player.spectator() || player.dimension() != Dimension.OVERWORLD
                || player.awaitingMineReturn() || pendingReturns.contains(player.id())) return false;
        return switch (current.admission(player.id())) {
            case PREPARING -> current.ticksLeft > 0;
            case DEFENDER, VOTER -> true;
            default -> false;
        };
    }

    public Optional<Offer> offerRepair(Participant player, Cell part, UUID token) {
        if (!canUseCore(player, part) || current.stage == Stage.REWARD) return Optional.empty();
        admit(player);
        var pending = repairs.get(player.id());
        if (pending != null && pending.battle() == battleId && pending.stage() == current.stage) {
            return Optional.of(pending);
        }
        int efficiency = current.stage == Stage.PREPARATION ? 100
                : current.learned.contains(Technology.FIELD_REPAIR) ? 75 : 50;
        var offer = new Offer(token, part, battleId, current.stage, efficiency, 0);
        repairs.put(player.id(), offer);
        return Optional.of(offer);
    }

    public Optional<Offer> repairOffer(UUID player) {
        return Optional.ofNullable(repairs.get(player));
    }

    public void closeRepair(UUID player) {
        repairs.remove(player);
    }

    public boolean producedBy(UUID player, String item, List<Participant> online) {
        if (current == null || online.stream().noneMatch(p -> p.id().equals(player)
                && participant(p) && canPrepare(p))) return false;
        return produced(item, online);
    }

    public boolean produced(String item, List<Participant> online) {
        if (paused || current == null || current.defeatPending()) return false;
        var assets = current.assets.afterProduction(item);
        if (assets == current.assets) return false;
        updateCore(current.health, assets, online);
        return true;
    }

    public Shop.Result buy(UUID player, UUID token, long number, String item, Shop.Inventory inventory,
                           List<Participant> online) {
        var offer = repairs.get(player);
        if (offer == null || !offer.token().equals(token) || offer.battle() != battleId
                || offer.stage() != Stage.PREPARATION || !preparationOpen()
                || online.stream().noneMatch(p -> p.id().equals(player) && canUseCore(p, offer.part()))) {
            return Shop.Result.CLOSED;
        }
        if (number < 0 || number > offer.nextPurchase()) return Shop.Result.OUT_OF_ORDER;
        if (number < offer.nextPurchase()) return Shop.Result.REPEATED;
        if (purchases.delivering(player)) return Shop.Result.OUT_OF_ORDER;
        repairs.put(player, offer.afterPurchaseRequest());
        var lot = Shop.catalog(current).stream().filter(goods -> goods.item().equals(item)).findFirst().orElse(null);
        if (lot == null) return Shop.Result.UNAVAILABLE;
        var assets = current.assets;
        if (assets.coins() < lot.price()) return Shop.Result.INSUFFICIENT;
        var order = purchases.next(player, history.defeats, battleId, lot);
        if (!inventory.fits(order)) return Shop.Result.NO_SPACE;
        // A transfer can trigger other inventory listeners before this call returns.
        current = current.withCore(current.health, assets.withCoins(assets.coins() - lot.price()));
        purchases.record(order);
        purchases.give(order, inventory);
        online.forEach(member -> member.send(current, false));
        return Shop.Result.BOUGHT;
    }

    public List<Shop.Order> purchases() {
        return purchases.orders();
    }

    public void restorePurchase(Shop.Order order) {
        if (current != null && order.siege() == history.defeats && order.battle() <= battleId && order.paid() > 0) {
            purchases.record(order);
        }
    }

    public List<CoreRepair.Expense> repairExpenses() {
        return purchases.expenses();
    }

    public void restoreRepairExpense(CoreRepair.Expense expense) {
        if (current != null && expense.siege() == history.defeats && expense.spent() > 0
                && expense.payment() != Payment.COINS) purchases.record(expense);
    }

    public CoreRepair.Expense repairExpense(UUID player, Payment payment) {
        return purchases.expense(player, payment);
    }

    public int deliverPurchases(Participant member, Shop.Receipts inventory) {
        if (current == null || current.defeatPending()) return 0;
        // Restore the old inventory before unpausing can let the player pick up fresh material.
        purchases.settle(member.id(), inventory);
        if (paused || !participant(member) || !canPrepare(member)) return 0;
        return purchases.recover(member.id(), inventory);
    }

    public Result repair(UUID player, UUID token, Payment payment, CoreRepair.Materials materials,
                         List<Participant> online) {
        var offer = repairs.get(player);
        if (offer == null || !offer.token().equals(token)) return Result.CLOSED;
        repairs.remove(player);
        if (current == null || offer.battle() != battleId || offer.stage() != current.stage
                || online.stream().noneMatch(p -> p.id().equals(player) && canUseCore(p, offer.part()))) {
            return Result.CLOSED;
        }
        if (current.health >= current.maxHealth()) return Result.FULL;
        if (payment != Payment.COINS && !materials.consume(payment)) return Result.INSUFFICIENT;
        var assets = current.assets;
        if (payment == Payment.COINS) {
            int price = current.repairPrice();
            if (assets.coins() < price) return Result.INSUFFICIENT;
            assets = assets.withCoins(assets.coins() - price);
        } else purchases.spend(player, history.defeats, payment, materials);
        double health = Math.min(current.maxHealth(), current.health + offer.restores(payment));
        updateCore(health, assets, online);
        return Result.REPAIRED;
    }

    private void updateCore(double health, BaseAssets assets, List<Participant> online) {
        current = current.withCore(health, assets);
        online.forEach(member -> member.send(current, false));
    }

    public boolean installDrill(Dimension dimension, Cell pos, GearRarity rarity, BooleanSupplier place) {
        return installDrill(dimension, pos, rarity, 0, place);
    }

    public boolean installDrill(Dimension dimension, Cell pos, GearRarity rarity, int remainder, BooleanSupplier place) {
        if (dimension != Dimension.MINING || paused || !canStayInMine(expeditions.generation())) return false;
        if (remainder < 0 || remainder >= AutoDrill.BLOCKS_PER_COAL) return false;
        var machine = new AutoDrill(AutoDrill.State.fresh(rarity, remainder), this::protectedFromDrilling);
        if (machines.putIfAbsent(pos, machine) != null) return false;
        if (place.getAsBoolean()) return true;
        machines.remove(pos, machine);
        return false;
    }

    public Optional<AutoDrill.State> drillAt(Cell pos) {
        return Optional.ofNullable(machines.get(pos)).map(AutoDrill::state);
    }

    public List<Cell> installedDrills() {
        return List.copyOf(machines.keySet());
    }

    public void restoreDrill(Cell pos, AutoDrill.State saved) {
        machines.putIfAbsent(pos, new AutoDrill(saved, this::protectedFromDrilling));
    }

    private boolean protectedFromDrilling(Cell part) {
        var exit = expeditions.exit();
        return machines.containsKey(part) || exit != null && (exit.equals(part) || MiningPortals.frame(exit, part));
    }

    public boolean removeDrill(Cell pos) {
        return !expeditions.changing() && !dismantling.contains(pos) && machines.remove(pos) != null;
    }

    public Optional<AutoDrill.Dismantled> dismantleDrill(Cell pos, BooleanSupplier remove) {
        var machine = machines.get(pos);
        if (machine == null || machine.running() || paused || !canStayInMine(expeditions.generation())
                || !dismantling.add(pos)) {
            return Optional.empty();
        }
        try {
            // Keep the original reservation order until the world confirms removal.
            if (!remove.getAsBoolean() || !machines.remove(pos, machine)) return Optional.empty();
            return Optional.of(machine.pack());
        } finally {
            dismantling.remove(pos);
        }
    }

    public int fuelDrill(Cell pos, int coal) {
        var machine = machines.get(pos);
        return machine == null || paused || expeditions.changing() || dismantling.contains(pos) ? 0 : machine.fuel(coal);
    }

    public boolean runDrill(Cell pos, AutoDrill.Ground ground, List<Participant> online) {
        if (current == null || paused || current.defeatPending() || expeditions.changing() || dismantling.contains(pos)) return false;
        var machine = machines.get(pos);
        return machine != null && machine.advance(pos, ground, (item, batch) -> deliver(item, batch, online));
    }

    public boolean deliver(String item, int count, List<Participant> online) {
        return deliver(item, new AutoDrill.Delivery(count, true), online);
    }

    private boolean deliver(String item, AutoDrill.Delivery batch, List<Participant> online) {
        if (paused || current == null || current.defeatPending() || batch.count() <= 0 || item.isBlank()) return false;
        var assets = current.assets.changeStock(item, batch.count());
        updateCore(current.health, batch.mined() ? assets.afterProduction(item) : assets, online);
        return true;
    }

    public record StorageAccess(Cell part, UUID token, long next) {}

    public boolean openStorage(Participant player, Cell part, UUID token) {
        if (!canUseCore(player, part)) return false;
        admit(player);
        storage.put(player.id(), new StorageAccess(part, token, 0));
        return true;
    }

    public Optional<StorageAccess> storageAccess(UUID player) {
        return Optional.ofNullable(storage.get(player));
    }

    public void closeStorage(UUID player) {
        storage.remove(player);
    }

    public int withdraw(UUID player, UUID token, long number, String item, IntUnaryOperator insert,
                        List<Participant> online) {
        var access = storage.get(player);
        if (access == null || !access.token.equals(token) || access.next != number) return 0;
        storage.put(player, new StorageAccess(access.part, token, number + 1));
        if (online.stream().noneMatch(p -> p.id().equals(player) && canUseCore(p, access.part))) return 0;
        var available = current.assets.stock().get(item);
        if (available == null) return 0;
        int requested = available.min(BigInteger.valueOf(64)).intValueExact();
        int given = insert.applyAsInt(requested);
        if (given < 0 || given > requested) throw new IllegalStateException("Invalid inventory transfer");
        if (given != 0) updateCore(current.health, current.assets.changeStock(item, -given), online);
        return given;
    }

    public void onBlockReplaced(Cell pos, Consumer<Cell> restoreCore) {
        if (!canRemoveOrMove(pos)) restoreCore.accept(pos);
    }

    public Optional<View> view() {
        return Optional.ofNullable(current);
    }

    public Placement placeCore(Target target, Dimension dimension, boolean confirming, Target preview,
                               Site site, List<Participant> online) {
        if (current != null) return Placement.ALREADY_PLACED;
        if (permanent.open()) return Placement.REWARD_PENDING;
        if (dimension != Dimension.OVERWORLD) return Placement.WRONG_WORLD;
        if (confirming && !target.equals(preview)) return Placement.NEED_PREVIEW;
        var center = target.center();

        var parts = coreParts(center);
        for (var part : parts) {
            if (!site.freeAndSupported(part)) return Placement.UNSUITABLE;
        }
        if (!confirming) return Placement.PREVIEW;
        var portal = InvasionPortal.plan(center, planner);
        if (portal == null) return Placement.LOADING;
        if (!site.install(parts)) return Placement.UNSUITABLE;
        var admitted = livingPlayers(online);
        lastDefeat = null;
        current = View.preparation(center, CORE_HEALTH, Wave.announce(1, admitted.size(), portal, planner))
                .withTechnologies(research.learned());
        siegeMembers.addAll(admitted);
        online.forEach(member -> member.send(current, true));
        return Placement.PLACED;
    }

    public Optional<View> lastDefeat() {
        return Optional.ofNullable(lastDefeat);
    }

    public boolean paused() {
        return paused;
    }

    private boolean participant(Participant member) {
        if (member.spectator() && !current.revivals.containsKey(member.id())
                && !pendingReturns.contains(member.id())) return false;
        return switch (current.stage) {
            case PREPARATION -> true;
            case BATTLE -> member.alive() && current.livingDefender(member.id());
            case RETURNING, REWARD -> current.defenders.contains(member.id());
            case DEFEAT -> false;
        };
    }

    public boolean disconnected(Participant leaving, List<Participant> remaining) {
        rings.remove(leaving.id());
        ready.remove(leaving.id());
        admit(leaving);
        if (current != null && current.stage == Stage.BATTLE && current.livingDefender(leaving.id())) {
            offlineDefenders.add(leaving.id());
        }
        if (pauseAfterFall) return false;
        boolean lostLivingPlayer = current != null && leaving.alive() && participant(leaving);
        if (pauseIfNeeded(remaining, lostLivingPlayer)) return true;
        settleResearch(0, remaining);
        if (permanent.open()) advancePermanent(0, remaining, planner.rewardDraw());
        if (!paused) finishIfAllVoted(remaining);
        return false;
    }

    public boolean pauseIfNeeded(List<Participant> online) {
        return pauseIfNeeded(online, false);
    }

    public boolean pauseAfterCombat(List<Participant> online, Runnable dueAttacks) {
        // A hit due on the tick of the last online defender's death can still end the siege.
        if (!needsPause(online, false)) return false;
        if (current.stage == Stage.BATTLE) dueAttacks.run();
        return pauseIfNeeded(online);
    }

    private boolean needsPause(List<Participant> online, boolean requireLiving) {
        if (paused || current == null || current.defeatPending()) return false;
        return pauseAfterFall || online.stream().noneMatch(member -> participant(member) && (!requireLiving || member.alive()));
    }

    private boolean pauseIfNeeded(List<Participant> online, boolean requireLiving) {
        if (!needsPause(online, requireLiving)) return false;
        pauseAfterFall = false;
        paused = true;
        ready.clear();
        repairs.clear();
        storage.clear();
        online.forEach(member -> member.paused(current));
        return true;
    }

    public boolean canResume(Participant member) {
        if (!paused || !member.alive() || !participant(member)) return false;
        return current.stage != Stage.REWARD || current.awaitingPortal() || canVote(member.id());
    }

    public boolean resume(UUID id, long battle, List<Participant> online) {
        if (battle != battleId || online.stream().noneMatch(member ->
                member.id().equals(id) && canResume(member))) return false;
        paused = false;
        if (current.stage == Stage.BATTLE) {
            offlineDefenders.addAll(current.defenders);
            online.forEach(member -> offlineDefenders.remove(member.id()));
            receiptsOnPause.forEach((player, received) -> inventoryLosses.merge(player, received, Long::max));
            receiptsOnPause.clear();
        } else if (current.stage == Stage.PREPARATION) {
            online.forEach(this::admit);
        }
        announceAfterReturn(online, online);
        settleResearch(0, online);
        return !paused;
    }

    private boolean active(long battle, Stage stage) {
        return !paused && current != null && battle == battleId && current.stage == stage;
    }

    private void announceAfterReturn(List<Participant> returning, List<Participant> online) {
        if (!finishIfAllVoted(online)) notifyPlayers(returning, true);
        // The result already announced the next stage. The returning miners still need their exits.
        else if (current != null) returnMiners(returning, battleId, current.stage);
    }

    private void notifyPlayers(List<Participant> online, boolean announcement) {
        var battle = battleId;
        var stage = current.stage;
        for (var member : online) {
            if (!active(battle, stage)) return;
            member.send(current, announcement);
        }
        if (announcement) returnMiners(online, battle, stage);
    }

    private void returnMiners(List<Participant> online, long battle, Stage stage) {
        for (var member : online) {
            if (!active(battle, stage)) return;
            member.returnIfNeeded().run();
        }
    }

    private boolean preparationOpen() {
        return !paused && current != null && current.stage == Stage.PREPARATION && current.ticksLeft > 0;
    }

    public boolean admit(Participant member) {
        return preparationOpen() && canPrepare(member) && siegeMembers.add(member.id());
    }

    public boolean canReady(Participant member) {
        return preparationOpen() && !expeditions.changing() && canPrepare(member);
    }

    public boolean onJoin(Participant member) {
        return onJoin(member, List.of(member));
    }

    /** Returns true on first admission to the current siege. Online includes the arriving player. */
    public boolean onJoin(Participant member, List<Participant> online) {
        offlineDefenders.remove(member.id());
        if (pauseAfterFall && !current.defeatPending()) return false;
        boolean admitted = admit(member);
        if (paused) member.paused(current);
        else if (current != null) announceAfterReturn(List.of(member), online);
        else if (lastDefeat != null) showDefeat(member, online, true);
        settleResearch(0, online);
        return admitted;
    }

    private void showDefeat(Participant member, List<Participant> online, boolean joining) {
        if (permanent.open()) settlePermanent(permanent, 0, online, planner.rewardDraw(), member.id());
        var event = joining ? Participant.Event.DEFEAT_RECAP : Participant.Event.UPDATE;
        member.receive().accept(new Participant.Notice(lastDefeat, event));
    }

    public boolean respawn(Participant member, List<Participant> online) {
        if (!member.alive()) return false;
        if (current != null && current.stage == Stage.PREPARATION && current.ticksLeft == 0 && advance(0, online)) {
            return true;
        }
        if (!paused && current != null && current.stage == Stage.REWARD) member.send(current, false);
        else if (lastDefeat != null) {
            showDefeat(member, online, false);
            settleResearch(0, online);
        } else onJoin(member, online);
        return false;
    }

    public Optional<DefenceArea> activeArea(List<Participant> online) {
        return paused || online.isEmpty() ? Optional.empty() : view().map(View::defenceArea);
    }

    public Set<UUID> readyPlayers() {
        return Set.copyOf(ready);
    }

    public boolean ready(UUID player, long battle, boolean confirm, List<Participant> online) {
        if (battle != battleId || !preparationOpen() || expeditions.changing()) return false;
        var living = livingPlayers(online);
        if (!living.contains(player)) return false;
        siegeMembers.addAll(living);
        ready.retainAll(living);
        boolean changed = confirm ? ready.add(player) : ready.remove(player);
        if (!changed) return false;
        countdown(current.ticksLeft, living, online, true);
        return true;
    }

    private boolean canPrepare(Participant player) {
        return player.alive() && !player.spectator() && !watchOnly(player.id())
                && !player.awaitingMineReturn() && !mustLeaveMine(player.dimension(), player.alive());
    }

    private Set<UUID> livingPlayers(List<Participant> online) {
        return online.stream().filter(this::canPrepare).map(Participant::id).collect(Collectors.toSet());
    }

    public boolean advance(int ticks, List<Participant> online) {
        if (ticks < 0) throw new IllegalArgumentException("Negative time");
        if (paused) return false;
        if (current == null) {
            settleResearch(ticks, online);
            return false;
        }
        if (current.stage != Stage.PREPARATION) return false;
        online.forEach(this::admit);
        if (expeditions.changing()) {
            settleResearch(ticks, online);
            return false;
        }
        if (online.isEmpty()) {
            ready.clear();
            return false;
        }
        int remaining = Math.max(0, current.ticksLeft - ticks);
        var living = remaining == 0 || !ready.isEmpty() ? livingPlayers(online) : Set.<UUID>of();
        boolean changed = ready.retainAll(living);
        // A roster change can start battle on the very first tick of this interval.
        if (!allReady(living) && (remaining > 0 || research.ticksLeft() < current.ticksLeft)) {
            settleResearch(ticks, online);
        }
        return countdown(remaining, living, online, changed || remaining % 20 == 0);
    }

    private boolean allReady(Set<UUID> living) {
        return !living.isEmpty() && ready.containsAll(living);
    }

    private boolean countdown(int remaining, Set<UUID> living, List<Participant> online, boolean notify) {
        boolean start = allReady(living) || remaining == 0 && !living.isEmpty();
        if (start) {
            siegeMembers.addAll(living);
            ready.clear();
            recallsUsed.clear();
        }
        current = new View(current.center, current.health, current.wave, start ? 0 : remaining,
                start ? Stage.BATTLE : Stage.PREPARATION, start ? living : Set.of(), Set.of(), 0, Map.of(),
                current.rewards, current.assets, current.revivals, Map.of(), current.learned);
        if ((start || remaining == 0) && research.open()) {
            research = research.close();
            reportResearch(online, Participant.Event.RESEARCH_CANCELLED);
        }
        if (start || notify) notifyPlayers(online, start);
        return start;
    }

    public void restoreEnemies(Set<UUID> enemies) {
        var hits = new HashMap<UUID, Long>();
        for (var enemy : enemies) hits.put(enemy, CoreAttack.NEVER_HIT);
        current = current.combat(current.health, current.fallen, current.deployed, hits);
    }

    public boolean deploy(Function<Wave.Group, UUID> spawnOne) {
        return deploy(portal -> {}, (group, feet) -> spawnOne.apply(group));
    }

    public boolean deploy(Consumer<Cell> open, BiFunction<Wave.Group, Cell, UUID> spawnOne) {
        if (deploying || !canDeploy(battleId)) return false;
        int places = Math.min(current.reserve(), LIVE_ENEMY_LIMIT - current.enemies().size());
        if (places <= 0) return false;
        deploying = true;
        try {
            return fillPlaces(battleId, places, open, spawnOne);
        } finally {
            deploying = false;
        }
    }

    private boolean canDeploy(long battle) {
        return active(battle, Stage.BATTLE) && !pauseAfterFall && !current.defeatPending();
    }

    private boolean fillPlaces(long battle, int places, Consumer<Cell> open, BiFunction<Wave.Group, Cell, UUID> spawnOne) {
        if (!InvasionPortal.approachesLoaded(current.center, planner) || !canDeploy(battle)) return false;
        var exits = new EnumMap<Wave.From, Iterator<Cell>>(Wave.From.class);
        int skip = current.deployed;
        boolean changed = false;
        for (var group : current.wave.groups()) {
            if (skip >= group.count()) {
                skip -= group.count();
                continue;
            }
            boolean first = !exits.containsKey(group.direction());
            var positions = exits.computeIfAbsent(group.direction(), side ->
                    new InvasionPortal(side, current.wave.portal()).exits(current.center, planner.surface()));
            for (int i = skip; i < group.count(); i++) {
                if (!positions.hasNext() || !canDeploy(battle)) return changed;
                var feet = positions.next();
                UUID enemy = spawnOne.apply(group, feet);
                if (enemy == null || battle != battleId || current.enemies().contains(enemy)) return changed;
                // Spawning can trigger another enemy's death. Keep the latest combat state.
                current = current.admitEnemy(enemy, group.rank());
                changed = true;
                if (group.enemy() == Wave.Enemy.BREACH_GOLEM) golem = new GolemCombat(enemy);
                if (group.builder()) builder = new Builder(enemy);
                if (first) open.accept(feet);
                first = false;
                if (--places == 0 || !canDeploy(battle)) return true;
            }
            skip = 0;
        }
        return changed;
    }

    public Optional<Builder> builder() {
        return Optional.ofNullable(builder);
    }

    public void restoreBuilder(Builder saved) {
        if (builder == null && current != null && current.stage == Stage.BATTLE
                && current.enemies().contains(saved.enemy()) && saved.supply() >= 0 && saved.supply() <= Builder.SUPPLY
                && current.wave.groups().stream().anyMatch(Wave.Group::builder)) {
            builder = saved;
        }
    }

    public Optional<GolemCombat> golem() {
        return Optional.ofNullable(golem);
    }

    public void restoreGolem(GolemCombat saved) {
        if (golem == null && current != null && current.stage == Stage.BATTLE
                && current.enemies().contains(saved.boss())
                && current.wave.groups().getFirst().enemy() == Wave.Enemy.BREACH_GOLEM) {
            golem = saved;
        }
    }

    public Optional<GolemCombat.Pulse> advanceGolem(UUID boss, long tick, Supplier<List<GolemCombat.Target>> nearby) {
        if (!active(battleId, Stage.BATTLE) || pauseAfterFall || current.defeatPending()
                || golem == null || !golem.boss().equals(boss) || !current.enemies().contains(boss)
                || tick <= golem.lastTick()) return Optional.empty();
        golem = golem.advance(tick);
        var pulse = golem.pulse(nearby, this::targetable);
        if (pulse.isPresent() && !pulse.get().impact()) golem = golem.warning(pulse.get().targets().keySet());
        return pulse;
    }

    public boolean warnedByGolem(UUID player) {
        return golem != null && !paused && current.livingDefender(player) && golem.warned().contains(player);
    }

    public Optional<Assault.Aim> aim(long tick, Assault enemy, List<Assault.Defender> players) {
        if (tick % CoreAttack.INTERVAL != 0 || !active(battleId, Stage.BATTLE)
                || !current.canAttackCore(enemy.enemy(), null)) {
            return Optional.empty();
        }
        return Optional.of(enemy.aim(current.center, players, this::targetable));
    }

    private boolean targetable(UUID id) {
        return current.livingDefender(id) && !offlineDefenders.contains(id) && !awaitingSafeReturn(id);
    }

    public boolean returnStranded(long tick, Assault.Aim aim, Function<Cell, Isolation.Space> inspect,
                                  Consumer<Cell> move) {
        long battle = battleId;
        if (tick % CoreAttack.INTERVAL != 0 || !canDeploy(battle) || !aim.atCore()
                || !current.center.equals(aim.center())) return false;
        var id = aim.attacker().enemy();
        var last = current.lastCoreHits.get(id);
        if (last == null || last != CoreAttack.NEVER_HIT && tick - last < CoreAttack.INTERVAL
                || !Isolation.sealed(aim.attacker(), inspect)
                || !InvasionPortal.approachesLoaded(current.center, planner)) return false;
        var portal = new InvasionPortal(current.wave.groups().getFirst().direction(), current.wave.portal());
        var exits = portal.exits(current.center, planner.surface());
        if (!exits.hasNext() || !canDeploy(battle) || !current.enemies().contains(id)) return false;
        var hits = new HashMap<>(current.lastCoreHits);
        hits.put(id, tick);
        current = current.combat(current.health, current.fallen, current.deployed, hits);
        move.accept(exits.next());
        return true;
    }

    public Map<UUID, Route> routes(long tick, List<Route.Options> options, Breach.World world) {
        if (tick % CoreAttack.INTERVAL != 0 || !active(battleId, Stage.BATTLE) || current.defeatPending()) return Map.of();
        var active = options.stream().filter(o -> current.enemies().contains(o.mob().enemy())).toList();
        return Route.choose(tick, active, breach, world);
    }

    public Breach.Block wallBlock(Cell part, Breach.Block block, boolean marked) {
        if (!marked || current == null || !Construction.inside(current.center, part)) return block;
        long bonuses = current.rewards.count(WaveRewards.Bonus.WALL);
        if (current.learned.contains(Technology.FORTIFICATION)) bonuses++;
        if (bonuses == 0 || block.strength() <= 0) return block;
        long strength = Math.ceilDiv(block.strength() * (10L + bonuses), 10L);
        return new Breach.Block(block.id(), (int) Math.min(Integer.MAX_VALUE, strength));
    }

    public Map<Cell, Breach.Damage> breaches() {
        return breach.snapshot();
    }

    public void restoreBreach(Cell part, Breach.Damage damage) {
        if (current != null && current.stage == Stage.BATTLE && canRemoveOrMove(part)) breach.restore(part, damage);
    }

    public int remaining(Cell part, Breach.Block block) {
        return breach.remaining(part, block);
    }

    public boolean restoreDoors(Breach.World world) {
        return breach.restoreDoors(world);
    }

    public boolean replaced(Cell part, Breach.World world) {
        boolean changed = breach.replaced(part, world);
        if (current == null || !current.assets.builderWorks().containsKey(part)) return changed;
        updateCore(current.health, current.assets.withWork(part, false), List.of());
        return true;
    }

    public boolean build(long tick, Approach way, Route route, Builder.Ground ground) {
        if (tick % CoreAttack.INTERVAL != 0 || !active(battleId, Stage.BATTLE) || current.defeatPending()
                || builder == null || !current.center.equals(way.core())
                || builder.plan(way, ground).filter(route::equals).isEmpty()) return false;
        var id = builder.enemy();
        var previous = current.lastCoreHits.get(id);
        if (previous == null || previous != CoreAttack.NEVER_HIT && tick - previous < CoreAttack.INTERVAL) return false;
        // Reserve the action before any synchronous block updates. Only spend blocks that entered the world.
        var last = new HashMap<>(current.lastCoreHits);
        last.put(id, tick);
        current = current.combat(current.health, current.fallen, current.deployed, last);
        long battle = battleId;
        for (var part : route.construction()) {
            if (!active(battle, Stage.BATTLE) || current.defeatPending() || builder == null
                    || !ground.replaceable(part) || !ground.place(part)) return false;
            if (current == null || battle != battleId) return false;
            updateCore(current.health, current.assets.withWork(part, true), List.of());
            if (builder != null) builder = new Builder(id, builder.supply() - 1);
        }
        return true;
    }

    public boolean breach(long tick, List<Breach.Blow> blows, Breach.World world) {
        if (!active(battleId, Stage.BATTLE) || current.defeatPending() || blows.isEmpty()) return false;
        var last = new HashMap<>(current.lastCoreHits);
        var attackers = new HashMap<Cell, Set<UUID>>();
        var blocks = new HashMap<Cell, Breach.Block>();
        for (var blow : blows) {
            var previous = last.get(blow.enemy());
            if (previous == null || previous != CoreAttack.NEVER_HIT && tick - previous < CoreAttack.INTERVAL) continue;
            var part = Breach.base(blow.part(), world);
            if (!canRemoveOrMove(part)) continue;
            var block = blocks.computeIfAbsent(part, world::block);
            if (block == null || block.strength() <= 0) continue;
            last.put(blow.enemy(), tick);
            attackers.computeIfAbsent(part, ignored -> new HashSet<>()).add(blow.enemy());
        }
        if (attackers.isEmpty()) return false;
        current = current.combat(current.health, current.fallen, current.deployed, last);
        attackers.forEach((part, ids) -> breach.hit(part, blocks.get(part), tick, ids, world));
        return true;
    }

    public Map<UUID, Cell> strikeCore(long tick, List<CoreAttack> attacks, List<Participant> online) {
        return strikeCore(tick, attacks, online, () -> {});
    }

    public Map<UUID, Cell> strikeCore(long tick, List<CoreAttack> attacks, List<Participant> online,
                                      Runnable pendingRepair) {
        if (paused || current == null || current.stage != Stage.BATTLE || current.defeatPending()) return Map.of();
        var hits = new HashMap<UUID, Cell>();
        var last = new HashMap<>(current.lastCoreHits);
        double health = current.health;
        for (var attack : attacks) {
            if (!current.canAttackCore(attack.enemy(), attack.target())) continue;
            var previous = last.get(attack.enemy());
            if (previous != CoreAttack.NEVER_HIT && tick - previous < CoreAttack.INTERVAL) continue;
            var part = attack.nearestPart(current.center);
            if (part.isEmpty()) continue;
            hits.put(attack.enemy(), part.get());
            last.put(attack.enemy(), tick);
            health = Math.max(0, health - CoreAttack.DAMAGE);
            if (health == 0) break;
        }
        if (!hits.isEmpty()) {
            current = current.combat(health, current.fallen, current.deployed, last);
            online.forEach(member -> member.send(current, false));
        }
        if (!current.defeatPending()) pendingRepair.run();
        return hits;
    }

    public boolean permitsHit(UUID attacker, boolean launched, boolean awaitingMineReturn) {
        return !paused && (launched || attacker == null || !awaitingMineReturn && !watchOnly(attacker));
    }

    public double incomingDamage(long battle, UUID enemy, double damage, UUID attacker, boolean trap) {
        if (!tracksEnemy(battle, enemy)) return damage;
        if (!trap && (attacker == null || !current.livingDefender(attacker))) return damage;
        return damageToEnemy(enemy, damage);
    }

    public double damageToEnemy(UUID enemy, double damage) {
        if (current == null || !current.enemies().contains(enemy)) return damage;
        if (paused) return 0;
        return damage * current.rewards.attackMultiplier();
    }

    public boolean enemyDied(UUID id, List<Participant> online) {
        return enemyDied(id, online, COINS_PER_POINT);
    }

    boolean enemyDied(UUID id, List<Participant> online, int coinsPerPoint) {
        return enemyDied(battleId, id, Wave.Rank.REGULAR, online, coinsPerPoint);
    }

    public boolean enemyDied(long battle, UUID id, Wave.Rank legacyRank, List<Participant> online) {
        return enemyDied(battle, id, legacyRank, online, COINS_PER_POINT);
    }

    private boolean enemyDied(long battle, UUID id, Wave.Rank legacyRank, List<Participant> online, int coinsPerPoint) {
        if (paused || !tracksEnemy(battle, id)) return false;
        pushers.forget(id);
        if (golem != null && golem.boss().equals(id)) golem = null;
        if (builder != null && builder.enemy().equals(id)) builder = null;
        var rank = current.enemyRanks.getOrDefault(id, legacyRank);
        current = current.payForDeath(id, rank, coinsPerPoint);
        if (rank == Wave.Rank.BOSS && current.wave.hasBoss() && defeatedBosses.add(current.wave.number())) {
            if (bossWitnessesDuringVolley == null) reportBoss(online, false, 0);
            else bossWitnessesDuringVolley.addAll(online);
        }
        if (current.remaining() > 0) online.forEach(member -> member.send(current, false));
        return true;
    }

    private void reportBoss(List<Participant> online, boolean cleared, long award) {
        var report = new Participant.BossReport(cleared, defeatedBosses.size(), award, history.researchPoints);
        var notice = new Participant.Notice(current, Participant.Event.BOSS, report);
        online.forEach(member -> member.receive().accept(notice));
    }

    public boolean defenderDied(Participant member) {
        if (!defenderDied(member.id())) return false;
        if (!current.defeatPending()) member.send(current, true);
        return true;
    }

    public boolean defenderDied(UUID id) {
        ready.remove(id);
        if (paused || current == null || current.stage != Stage.BATTLE
                || !current.livingDefender(id) || awaitingSafeReturn(id)) return false;
        markFallen(id);
        return true;
    }

    private void markFallen(UUID id) {
        var fallen = new HashSet<>(current.fallen);
        fallen.add(id);
        current = current.combat(current.health, fallen, current.deployed, current.lastCoreHits);
        // Login and logout can run between the fall and the last core hit of this tick.
        if (!paused && !current.defeatPending() && current.defenders.stream()
                .allMatch(defender -> fallen.contains(defender) || offlineDefenders.contains(defender))) {
            pauseAfterFall = true;
        }
    }

    public Outcome finishBattle(List<Participant> online) {
        return finishBattle(online, part -> {}, center -> {});
    }

    public Outcome finishBattle(List<Participant> online, Consumer<Cell> removeCore, Consumer<Cell> loseBase) {
        return finishBattle(battleId, online, removeCore, loseBase);
    }

    public Outcome finishBattle(long battle, List<Participant> online, Consumer<Cell> removeCore, Consumer<Cell> loseBase) {
        if (paused || battle != battleId || current == null || current.stage != Stage.BATTLE) return Outcome.UNDECIDED;
        if (current.defeatPending()) {
            pauseAfterFall = false;
            golem = null;
            builder = null;
            breach.clear();
            offlineDefenders.clear();
            var defeat = new View(current.center, 0, current.wave, 0, Stage.DEFEAT, current.defenders,
                    current.fallen, current.wave.count(), Map.of(), WaveRewards.NONE, BaseAssets.EMPTY);
            pendingReturns.addAll(current.defenders);
            rememberObservers(current, history.defeats + 1, battleId);
            current.defenders.forEach(id -> returnDefeats.put(id, observerOutcomes.get(id).sequence));
            history = history.lost(current, defeatedBosses.size());
            permanent = permanent.start(current.wave.number() - 1, history.lastBosses);
            history = history.extraPoints(permanent.extraPointsSince(0));
            defeatedBosses.clear();
            siegeMembers.forEach(id -> inventoryLosses.merge(id, 1L, Long::sum));
            siegeMembers.clear();
            receiptsOnPause.clear();
            storage.clear();
            purchases.clear();
            lastDefeat = defeat;
            machines.clear();
            weapons.clear();
            pushers.clear();
            projectiles.clear();
            weaponTick = -1;
            completedRevivals.clear();
            current = null;
            expeditions.closeAfter(battleId++);
            coreParts(defeat.center).forEach(removeCore);
            loseBase.accept(defeat.center);
            online.forEach(member -> member.send(defeat, true));
            return Outcome.DEFEAT;
        }
        if (pauseAfterFall || current.remaining() != 0 || online.stream().noneMatch(member -> member.alive() && !member.spectator()
                && current.livingDefender(member.id()))) return Outcome.UNDECIDED;
        breach.clear();
        offlineDefenders.clear();
        storage.clear();
        long previousPoints = history.researchPoints;
        history = history.cleared(current.wave);
        pushers.clear();
        projectiles.clear();
        weaponTick = -1;
        var revivals = new HashMap<>(current.revivals);
        current.fallen.forEach(id -> revivals.put(id, nextRevival(id)));
        expeditions.closeAfter(battleId++);
        current = new View(current.center, current.health, current.wave, 0, Stage.RETURNING, current.defenders,
                Set.of(), current.deployed, Map.of(), current.rewards, current.assets, revivals, Map.of(), current.learned);
        if (current.wave.hasBoss()) reportBoss(online, true, history.researchPoints - previousPoints);
        if (!openVote(online)) online.forEach(member -> member.send(current, true));
        return Outcome.VICTORY;
    }

    public Map<UUID, Revival> completedRevivals() {
        return Map.copyOf(completedRevivals);
    }

    public void restoreRevivals(Map<UUID, Revival> restored) {
        completedRevivals.putAll(restored);
    }

    public Revival nextRevival(UUID id) {
        var previous = completedRevivals.getOrDefault(id, Revival.NONE);
        return new Revival(battleId, false, previous.sequence + 1);
    }

    private boolean observing(UUID id) {
        return current != null && current.stage == Stage.BATTLE && current.fallen.contains(id);
    }

    public ObserverMode observerMode(UUID id, Observation saved) {
        if (!observing(id)) return ObserverMode.INACTIVE;
        if (saved.receipt.settled > lossSequence(id) || saved.returned(history.defeats, nextRevival(id))) {
            return ObserverMode.REPLAY;
        }
        return ObserverMode.WATCH;
    }

    public boolean reconcileRevival(UUID id, Observation player) {
        if (returnOutsideSiege(id, player)) return false;
        boolean sameSiege = player.defeats == history.defeats;
        boolean participated = !player.event.rollback && !player.event.equals(Revival.NONE);
        boolean recorded = current != null && sameSiege && participated && siegeMembers.add(id);
        if (current != null && current.defeatPending()) return recorded;
        if (sameSiege && !player.event.equals(Revival.NONE) && player.receipt.settled > lossSequence(id)) {
            recordPriorLosses(id, player.receipt.settled);
            recorded = true;
        }
        if (observing(id)) return recorded;
        // World and player saves can each be ahead of the other by a completed return.
        var completed = completedRevivals.getOrDefault(id, Revival.NONE);
        var event = player.event;
        if (current == null) {
            if (!player.returned(history.defeats, completed) || completed.covers(event)) return recorded;
            completedRevivals.put(id, event);
            return true;
        }
        var pending = current.revivals.getOrDefault(id, completed);
        if (sameSiege && player.fallen && !pending.includesDeath(event)) {
            if (!event.rollback && current.stage == Stage.BATTLE && event.battle == battleId && current.livingDefender(id)) {
                markFallen(id);
                if (current.defeatPending()) paused = false;
                return true;
            }
            pending = event.battle >= battleId ? event.afterRollback() : event;
        }
        if (player.receipt.settled > lossSequence(id)) {
            // A later loss also closes an earlier victory, even when its receipt was cleared.
            if (!pending.equals(Revival.NONE)) completedRevivals.put(id, pending);
            pending = Revival.NONE;
        } else if (player.returned(history.defeats, pending)) {
            if (!completed.covers(event)) {
                completedRevivals.put(id, event);
                recorded = true;
            }
            pending = Revival.NONE;
        }
        if (pending.equals(current.revivals.getOrDefault(id, Revival.NONE))) return recorded;
        var updated = new HashMap<>(current.revivals);
        if (pending.equals(Revival.NONE)) updated.remove(id);
        else updated.put(id, pending);
        current = current.withRevivals(updated);
        return true;
    }

    public boolean revive(UUID id, Cell shared, Function<ReturnPoint, ReturnPoint.Landing> inspect,
                          Function<Cell, ReturnPoint.Surface> surface, Predicate<ReturnPoint> teleport) {
        if (paused || current == null || !current.revivals.containsKey(id) || current.defeatPending()
                || !reviving.add(id)) return false;
        try {
            var before = current;
            var point = ReturnPoint.required(before.center, shared, ReturnPoint.Route.OBSERVER, inspect, surface,
                    () -> !paused && current == before);
            if (point == null || point.dimension() != Dimension.OVERWORLD || !inspect.apply(point).ready()
                    || paused || current != before || !teleport.test(point)) return false;
            if (current == null || !before.revivals.get(id).equals(current.revivals.get(id))) return false;
            var remaining = new HashMap<>(current.revivals);
            completedRevivals.put(id, remaining.remove(id));
            current = current.withRevivals(remaining);
            expeditions.forgetEntrance(id);
            return true;
        } finally {
            reviving.remove(id);
        }
    }

    public boolean repairDiscountUnlocked() {
        return permanent.unlocked().contains(PermanentRewards.Reward.DISCOUNT);
    }

    public void unlockRepairDiscount() {
        permanent = permanent.unlock(PermanentRewards.Reward.DISCOUNT);
    }

    public boolean canCraft(String output) {
        var required = PermanentRewards.RECIPES.get(output);
        return required == null || permanent.unlocked().contains(required);
    }

    public Research research() {
        return research;
    }

    public void restoreResearch(Research saved) {
        research = saved;
        if (current != null) current = current.withTechnologies(saved.learned());
    }

    public Research.Access researchAccess(Participant member) {
        if (paused) return Research.Access.PAUSED;
        if (current != null && !preparationOpen()) return Research.Access.WRONG_PHASE;
        if (member.spectator() && !watchOnly(member.id())) return Research.Access.SPECTATOR;
        return Research.Access.ALLOWED;
    }

    private Set<UUID> researchers(List<Participant> online) {
        return online.stream().filter(p -> researchAccess(p) == Research.Access.ALLOWED)
                .map(Participant::id).collect(Collectors.toSet());
    }

    public boolean propose(long revision, UUID player, Research.Technology target, List<Participant> online) {
        if (revision != research.revision() || !researchers(online).contains(player)) return false;
        var proposed = research.propose(target, history.researchPoints);
        if (research == proposed) return false;
        research = proposed;
        reportResearch(online, Participant.Event.RESEARCH_OPEN);
        return true;
    }

    public boolean voteResearch(long revision, UUID player, boolean support, int number, List<Participant> online) {
        if (revision != research.revision() || !researchers(online).contains(player)) return false;
        var voted = research.vote(player, support, number);
        if (voted == research) return false;
        research = voted;
        settleResearch(0, online);
        return true;
    }

    private void settleResearch(int ticks, List<Participant> online) {
        if (!research.open()) return;
        var previous = research;
        research = research.advance(ticks, researchers(online), history.researchPoints);
        if (!research.open()) {
            boolean learned = !previous.learned().equals(research.learned());
            if (learned) {
                history = history.extraPoints(-research.technology().price());
                if (current != null) current = current.withTechnologies(research.learned());
            }
            reportResearch(online, Participant.Event.RESEARCH_RESULT);
            if (learned && current != null) {
                switch (research.technology()) {
                    case STRONG_SHELL, RESERVES, SUPPLY -> notifyPlayers(online, false);
                }
            }
        } else if (ticks == 0 || previous.ticksLeft() != research.ticksLeft() && research.ticksLeft() % 20 == 0) {
            reportResearch(online, Participant.Event.RESEARCH);
        }
    }

    private void reportResearch(List<Participant> online, Participant.Event event) {
        var notice = new Participant.Notice(current != null ? current : lastDefeat, event);
        online.forEach(member -> member.receive().accept(notice));
    }

    public PermanentRewards permanent() {
        return permanent;
    }

    public void restorePermanent(PermanentRewards saved) {
        permanent = saved.finishIfOnlyPoints();
        history = history.extraPoints(permanent.extraPointsSince(saved.granted().size()));
    }

    public boolean canChoosePermanent(Participant member) {
        return permanent.open() && (!member.spectator() || pendingReturns.contains(member.id()));
    }

    public void votingAccessChanged(Participant member, List<Participant> online) {
        if (research.open()) settleResearch(0, online);
        else if (current == null) reportResearch(List.of(member), Participant.Event.RESEARCH);
        if (!permanent.open()) return;
        if (!settlePermanent(permanent, 0, online, planner.rewardDraw(), null)) {
            member.receive().accept(new Participant.Notice(lastDefeat, Participant.Event.PERMANENT));
        }
    }

    public boolean votePermanent(long ballot, int wave, int round, UUID player, int option, int number,
                                 List<Participant> online, IntUnaryOperator draw) {
        if (!permanent.open() || ballot != battleId || lastDefeat == null
                || wave != lastDefeat.wave.number() || round != permanent.round()) return false;
        if (online.stream().noneMatch(p -> p.id().equals(player) && canChoosePermanent(p))) return false;
        var voted = permanent.vote(player, option, number);
        if (voted == permanent) return false;
        settlePermanent(voted, 0, online, draw, null);
        return true;
    }

    public void advancePermanent(int ticks, List<Participant> online, IntUnaryOperator draw) {
        if (ticks < 0) throw new IllegalArgumentException("Negative time");
        if (permanent.open()) settlePermanent(permanent, ticks, online, draw, null);
    }

    private boolean settlePermanent(PermanentRewards voted, int ticks, List<Participant> online, IntUnaryOperator draw,
                                    UUID receivingDefeat) {
        var eligible = online.stream().filter(this::canChoosePermanent).map(Participant::id).collect(Collectors.toSet());
        if (eligible.isEmpty()) return false;
        boolean changed = voted != permanent;
        int previous = permanent.granted().size();
        permanent = voted.advance(ticks, eligible, draw, lastDefeat.wave.number() - 1);
        boolean granted = permanent.granted().size() > previous;
        if (granted) history = history.extraPoints(permanent.extraPointsSince(previous));
        if (changed || granted || ticks > 0 && permanent.ticksLeft() % 20 == 0) {
            var event = granted ? Participant.Event.PERMANENT_RESULT : Participant.Event.PERMANENT;
            var notice = new Participant.Notice(lastDefeat, event);
            for (var member : online) {
                if (!member.id().equals(receivingDefeat)) member.receive().accept(notice);
            }
        }
        return granted;
    }

    public boolean openVote(List<Participant> online) {
        if (paused || current == null || current.stage != Stage.RETURNING
                || online.stream().anyMatch(member -> current.revivals.containsKey(member.id())
                        || current.defenders.contains(member.id()) && awaitingSafeReturn(member.id()))) return false;
        var offer = current.rewards.offer(repairDiscountUnlocked(), planner.rewardDraw());
        current = new View(current.center, current.health, current.wave, RewardVote.DURATION, Stage.REWARD, current.defenders,
                Set.of(), current.deployed, Map.of(), offer, current.assets, current.revivals, Map.of(), current.learned);
        online.forEach(member -> member.send(current, true));
        return true;
    }

    public boolean vote(long ballot, int wave, UUID player, int option, int number,
                        List<Participant> online, IntUnaryOperator draw) {
        if (ballot != battleId || current == null || option < 0 || option >= current.rewards.options().size()) return false;
        if (number != current.rewards.voteNumber(player) + 1) return false;
        return vote(wave, player, current.rewards.options().get(option), online, draw);
    }

    public boolean vote(int wave, UUID player, WaveRewards.Bonus bonus, List<Participant> online,
                        IntUnaryOperator draw) {
        if (paused || current == null || current.stage != Stage.REWARD || current.wave.number() != wave) return false;
        if (!canVote(player) || online.stream().noneMatch(p -> p.id().equals(player))) return false;
        if (!current.rewards.options().contains(bonus)) return false;
        settle(current.ticksLeft, current.rewards.vote(player, bonus), online, draw);
        return true;
    }

    public void advanceVote(int ticks, List<Participant> online, IntUnaryOperator draw) {
        if (paused || current == null || current.stage != Stage.REWARD || online.isEmpty()) return;
        if (ticks < 0) throw new IllegalArgumentException("Negative time");
        if (current.awaitingPortal()) {
            prepareNextWave(online);
            if (!current.awaitingPortal()) online.forEach(member -> member.send(current, true));
            return;
        }
        settle(Math.max(0, current.ticksLeft - ticks), current.rewards, online, draw);
    }

    private boolean canVote(UUID id) {
        return current.admission(id) == Admission.VOTER && !awaitingSafeReturn(id);
    }

    private Set<UUID> voters(List<Participant> online) {
        return online.stream().map(Participant::id).filter(this::canVote).collect(Collectors.toSet());
    }

    private boolean finishIfAllVoted(List<Participant> online) {
        if (current == null || current.stage != Stage.REWARD || current.awaitingPortal()) return false;
        var eligible = voters(online);
        if (!current.rewards.allVoted(eligible)) return false;
        finishVote(current.rewards, eligible, online, planner.rewardDraw());
        return true;
    }

    private void settle(int remaining, WaveRewards rewards, List<Participant> online, IntUnaryOperator draw) {
        var eligible = voters(online);
        if (remaining > 0 && !rewards.allVoted(eligible)) {
            current = new View(current.center, current.health, current.wave, remaining, Stage.REWARD,
                    current.defenders, Set.of(), current.deployed, Map.of(), rewards, current.assets, current.revivals,
                    Map.of(), current.learned);
            if (remaining % 20 == 0) online.forEach(member -> member.send(current, false));
            return;
        }
        finishVote(rewards, eligible, online, draw);
    }

    private void finishVote(WaveRewards rewards, Set<UUID> eligible, List<Participant> online, IntUnaryOperator draw) {
        var result = rewards.resolve(eligible, draw);
        double health = current.health + (result.last() == WaveRewards.Bonus.CORE ? CORE_INCREASE : 0);
        // A closed vote survives a restart even when the approaches are still loading.
        current = new View(current.center, health, current.wave, 0, Stage.REWARD, current.defenders,
                Set.of(), current.deployed, Map.of(), result, current.assets, current.revivals, Map.of(), current.learned);
        prepareNextWave(online);
        online.forEach(member -> member.rewardResult(current));
    }

    private void prepareNextWave(List<Participant> online) {
        var admitted = livingPlayers(online);
        var next = Wave.announce(current.wave.number() + 1, admitted.size(), current.center, planner);
        if (next == null) return;
        current = new View(current.center, current.health, next, next.preparationTicks(), Stage.PREPARATION,
                Set.of(), Set.of(), 0, Map.of(), current.rewards, current.assets, current.revivals, Map.of(), current.learned);
        siegeMembers.addAll(admitted);
    }
}
