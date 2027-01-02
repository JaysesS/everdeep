package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import dev.jayse.everdeep.siege.Weapon;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.Siege.Outcome.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.finishRewards;
import static org.junit.jupiter.api.Assertions.*;

class FirstBossTest {
    private final Cell core = new Cell(0, 68, 0);
    private final List<Participant.BossReport> left = new ArrayList<>();
    private final List<Participant.BossReport> right = new ArrayList<>();
    private final List<Component> chat = new ArrayList<>();
    private final List<CompoundTag> checkpoints = new ArrayList<>();
    private final List<Participant> team = List.of(member(1, left), member(2, right));
    private SiegeData data = preparation(10);
    private long nextEnemy;

    private Participant member(int number, List<Participant.BossReport> reports) {
        return new Participant(new UUID(1, number), OVERWORLD, true, false, notice -> {
            if (notice.boss() == null) return;
            data.beforeRewardNotice(notice, () -> checkpoints.add(data.save(new CompoundTag(), null)));
            var display = new SiegeDisplay(c -> fail(), chat::add, c -> fail(), c -> fail());
            display.deliver(data, notice, () -> fail(), () -> fail(), () -> fail(), () -> fail());
            reports.add(notice.boss());
        });
    }

    private SiegeData preparation(int wave) {
        return new SiegeData(new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(wave, 2, core, ZOMBIES))));
    }

    private Siege.View view() {
        return data.siege().view().orElseThrow();
    }

    private void reload() {
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var siege = data.siege();
        if (siege.view().isPresent()) {
            assertTrue(siege.pauseIfNeeded(List.of()));
            assertTrue(siege.resume(team.getFirst().id(), siege.battleId(), team));
        }
    }

    private void renewMine() {
        var siege = data.siege();
        if (siege.expeditions().changing()) {
            assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        }
    }

    private void deploy() {
        assertTrue(data.siege().deploy(group -> new UUID(2, ++nextEnemy)));
    }

    private void start() {
        renewMine();
        assertTrue(data.siege().advance(view().ticksLeft(), team));
        deploy();
    }

    private UUID boss() {
        return view().enemies().stream().filter(id -> view().enemyRanks().get(id) == Wave.Rank.BOSS)
                .findFirst().orElseThrow();
    }

    private void kill(UUID id) {
        long battle = data.siege().battleId();
        assertFalse(data.enemyDied(battle - 1, id, Wave.Rank.BOSS, team));
        assertTrue(data.enemyDied(battle, id, Wave.Rank.REGULAR, team));
        assertFalse(data.enemyDied(battle, id, Wave.Rank.BOSS, team));
    }

    private void clearEnemies() {
        while (view().remaining() > 0) {
            if (view().enemies().isEmpty()) deploy();
            view().enemies().forEach(this::kill);
        }
    }

    private Siege.Outcome finish() {
        return data.finishBattle(data.siege().battleId(), team, c -> {}, (c, a) -> {});
    }

    private void clear() {
        clearEnemies();
        long battle = data.siege().battleId();
        assertEquals(VICTORY, finish());
        assertEquals(UNDECIDED, data.finishBattle(battle, team, c -> fail(), (c, a) -> fail()));
        assertEquals(UNDECIDED, finish());
        int wave = view().wave().number();
        for (var member : team) {
            assertTrue(data.siege().vote(wave, member.id(), WaveRewards.Bonus.DAMAGE, team, n -> fail()));
        }
    }

    private void lose() {
        for (var member : team) assertTrue(data.siege().defenderDied(member));
        assertEquals(DEFEAT, finish());
        assertEquals(UNDECIDED, finish());
        reload();
    }

    private void restart() {
        var siege = data.siege();
        for (var member : team) {
            assertTrue(siege.returnAfterDefeat(member.id(), null, core,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        }
        renewMine();
        var target = new Siege.Target(core, new Cell(0, 67, 0));
        finishRewards(siege, team);
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        }, team));
        assertEquals(0, siege.defeatedBosses().size());
    }

    private void reach(int wave) {
        while (view().wave().number() < wave) {
            start();
            clear();
        }
        start();
    }

    @Test
    void firstModelScenario19PaysEachNumberOnceButCountsEveryActualKill() {
        start();
        var firstBoss = boss();
        kill(firstBoss);
        assertEquals(UNDECIDED, finish());
        reload();
        assertFalse(data.enemyDied(data.siege().battleId(), firstBoss, Wave.Rank.BOSS, team));
        assertEquals(Set.of(10), data.siege().defeatedBosses());
        var awards = new ArrayList<Long>();
        awards.add(left.getLast().award());
        lose();
        assertEquals(2, data.siege().permanent().total());
        assertEquals(1, data.siege().history().lastBosses());
        assertEquals(1, data.siege().history().researchPoints());
        assertTrue(data.siege().history().bossVictories().isEmpty());
        restart();
        reach(10);
        clear();
        reload();
        assertEquals(3, data.siege().history().researchPoints());
        assertEquals(Set.of(10), data.siege().history().bossVictories());
        awards.add(left.getLast().award());
        var progress = new ArrayList<Component>();
        SiegeDisplay.progress(data.siege(), progress::add);
        assertEquals(List.of(Component.translatable("everdeep.boss.progress", 1, 3L)), progress);
        start();
        lose();
        assertEquals(2, data.siege().permanent().total());
        assertEquals(1, data.siege().history().lastBosses());
        restart();
        reach(10);
        clear();
        awards.add(left.getLast().award());
        assertEquals(4, data.siege().history().researchPoints());
        reach(20);
        clear();
        awards.add(left.getLast().award());
        assertEquals(6, data.siege().history().researchPoints());
        start();
        lose();
        assertEquals(3, data.siege().permanent().total());
        var history = data.siege().history();
        assertEquals(2, history.lastBosses());
        assertEquals(Set.of(10, 20), history.bossVictories());
        assertEquals(7, history.researchPoints());
        assertEquals(List.of(0L, 2L, 0L, 2L), awards);
        progress.clear();
        SiegeDisplay.progress(data.siege(), progress::add);
        assertEquals(List.of(Component.translatable("everdeep.boss.progress", 2, 7L)), progress);
        assertEquals(List.of(1, 1, 1, 2), left.stream().filter(r -> !r.cleared())
                .map(Participant.BossReport::defeated).toList());
        assertEquals(7, left.size());
        assertEquals(left, right);
        assertEquals(14, chat.size());
        assertEquals(Component.translatable("everdeep.boss.defeated", 10, 1, 0L, 0L), chat.getFirst());
        assertEquals(Component.translatable("everdeep.boss.cleared", 20, 2, 2L, 6L), chat.getLast());
        for (int i = 0; i < chat.size(); i += 2) assertEquals(chat.get(i), chat.get(i + 1));
    }

    @Test
    void anOldRecordAloneDoesNotProveAPreviousBossAward() {
        var old = data.save(new CompoundTag(), null);
        old.putInt("format", 24);
        old.putInt("bestClearedWave", 15);
        old.remove("researchPoints");
        old.remove("bossVictories");
        old.remove("lastBosses");
        old.remove("defeatedBosses");
        data = SiegeData.load(old, ZOMBIES);
        assertEquals(new Siege.History(0, 15), data.siege().history());
        start();
        clear();
        reload();
        assertEquals(15, data.siege().history().bestClearedWave());
        assertEquals(Set.of(10), data.siege().history().bossVictories());
        assertEquals(2, data.siege().history().researchPoints());
    }

    @Test
    void aCheckpointDuringRecountCannotBringBackThePaidEnemy() {
        start();
        var id = boss();
        var old = data.save(new CompoundTag(), null);
        old.putInt("format", 2);
        data = SiegeData.load(old, ZOMBIES);
        assertTrue(data.awaitingEnemies());
        kill(id);
        data = SiegeData.load(checkpoints.getLast(), ZOMBIES);
        assertFalse(data.recountEnemy(data.siege().battleId(), id, 10));
        assertEquals(Set.of(10), data.siege().defeatedBosses());
    }

    @Test
    void teamProgressShowsZeroBossesAndTheGuaranteeOnLossAndRejoining() {
        start();
        var display = new SiegeDisplay(c -> {}, chat::add, c -> {}, c -> {});
        var member = new Participant(team.getFirst().id(), OVERWORLD, true, false, notice ->
                display.deliver(data, notice, team::getFirst, () -> {}, () -> {}, () -> {}));
        team.forEach(player -> assertTrue(data.siege().defenderDied(player.id())));
        assertEquals(DEFEAT, data.siege().finishBattle(List.of(member)));
        var summary = Component.translatable("everdeep.boss.progress", 0, 1L);
        assertTrue(chat.contains(summary));
        chat.clear();
        reload();
        data.onJoin(member);
        assertTrue(chat.contains(summary));
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void aBossCheckpointIncludesTheWholeHitAndConsumesItsProjectile(Weapon.Kind kind) {
        var weapon = new Cell(4, 68, 0);
        var shooter = team.getFirst();
        var siege = data.siege();
        assertTrue(siege.installWeapon(shooter, weapon, kind, GearRarity.COMMON, 0, () -> true));
        siege.loadWeapon(shooter, weapon, kind, 1);
        start();
        var boss = boss();
        var second = view().enemies().stream().filter(id -> !id.equals(boss)).findFirst().orElseThrow();
        var hits = new ArrayList<UUID>();
        var field = new Weapon.Field() {
            public Weapon.Target target(UUID id) {
                if (boss.equals(id)) return new Weapon.Target(id, 7.5, 68.5, .5, .6875, .9, .6875);
                if (second.equals(id)) return new Weapon.Target(id, 8.5, 68.5, .5);
                return null;
            }

            public Projectile.Contact obstruction(Cell origin, Projectile.Path path) { return null; }
            public void fly(Weapon.Kind projectile, Projectile.Path path) {}

            public void hit(Weapon.Shot shot) {
                for (var enemy : shot.hits()) {
                    hits.add(enemy.id());
                    kill(enemy.id());
                }
            }
        };
        assertTrue(siege.fireWeapon(weapon, 1, field));
        for (int tick = 2; tick <= 4; tick++) siege.advanceProjectiles(tick, field);
        var expected = kind == Weapon.Kind.TURRET ? List.of(boss) : List.of(boss, second);
        assertEquals(expected, hits);
        assertEquals(1, checkpoints.size());
        var afterHit = view();
        data = SiegeData.load(checkpoints.getFirst(), ZOMBIES);
        assertEquals(Set.of(10), data.siege().defeatedBosses());
        assertEquals(0, data.siege().weaponAt(weapon).orElseThrow().ammo());
        assertEquals(afterHit.assets().coins(), view().assets().coins());
        assertEquals(afterHit.enemies(), view().enemies());
        assertTrue(data.siege().projectiles().isEmpty());
        for (int tick = 5; tick < 15; tick++) data.siege().advanceProjectiles(tick, field);
        assertEquals(expected, hits);
    }

    @Test
    void miniBossAndForgedRanksNeverCountAsBosses() {
        data = preparation(5);
        start();
        for (var id : view().enemies()) assertTrue(data.enemyDied(data.siege().battleId(), id, Wave.Rank.BOSS, team));
        clear();
        reload();
        assertTrue(data.siege().defeatedBosses().isEmpty());
        assertTrue(data.siege().history().bossVictories().isEmpty());
        assertTrue(left.isEmpty());
        assertTrue(right.isEmpty());
    }

    @Test
    void bossAndLastDefenderFallingInTheSameTickEarnNoFirstVictoryPoints() {
        start();
        var boss = boss();
        view().enemies().stream().filter(id -> !id.equals(boss)).forEach(this::kill);
        for (var member : team) assertTrue(data.siege().defenderDied(member));
        kill(boss);
        assertEquals(DEFEAT, finish());
        reload();
        assertEquals(1, data.siege().history().lastBosses());
        assertEquals(1, data.siege().history().researchPoints());
        assertEquals(1, left.size());
        assertFalse(left.getFirst().cleared());
    }

    @Test
    void pointsAreCommittedBeforeObserverReturnAndNeverRepeatedOnReload() {
        start();
        var boss = boss();
        view().enemies().stream().filter(id -> !id.equals(boss)).forEach(this::kill);
        kill(boss);
        assertTrue(data.siege().defenderDied(team.getLast()));
        assertEquals(VICTORY, finish());
        assertEquals(Siege.Stage.RETURNING, view().stage());
        var earned = data.siege().history().researchPoints();
        assertTrue(earned > 0);
        assertEquals(earned, left.getLast().award());
        assertEquals(earned, left.getLast().balance());
        assertEquals(2, checkpoints.size());
        data = SiegeData.load(checkpoints.getLast(), ZOMBIES);
        assertEquals(earned, data.siege().history().researchPoints());
        assertTrue(data.siege().openVote(List.of(team.getFirst())));
        assertEquals(UNDECIDED, finish());
        assertEquals(2, left.size());
        assertEquals(left, right);
    }
}
