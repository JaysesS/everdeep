package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.GearRarity.COMMON;
import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class TurretTest implements Turret.Field {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell gun = core.offset(4, 0, 0);
    private final UUID ordinary = new UUID(0, 1);
    private final UUID zombie = new UUID(1, 1);
    private final Participant player = new Participant(new UUID(2, 1), OVERWORLD, true, false, notice -> {});
    private final List<Participant> team = List.of(player);
    private final Wave wave = Wave.announce(1, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Map<UUID, Turret.Target> mobs = new HashMap<>();
    private final Map<UUID, Double> health = new HashMap<>();
    private final List<Turret.Shot> shots = new ArrayList<>();
    private final Set<UUID> hidden = new HashSet<>();

    private void at(UUID id, double distance) {
        mobs.put(id, new Turret.Target(id, gun.x() + .5 + distance, gun.y() + .5, gun.z() + .5));
        health.put(id, 20d);
    }

    @Override public Turret.Target target(UUID id) { return mobs.get(id); }
    @Override public boolean visible(Cell pos, Turret.Target target) { return !hidden.contains(target.id()); }
    @Override public void hit(Turret.Shot shot) {
        shots.add(shot);
        health.compute(shot.target().id(), (id, value) -> value - shot.damage());
    }

    @Test
    void scenario39OneArrowHitsOnlyTheMoreDistantWaveZombie() {
        assertTrue(siege.installTurret(player, gun, COMMON, 0, () -> true));
        assertEquals(1, siege.loadTurret(player, gun, 1));
        at(ordinary, 2);
        at(zombie, 6);
        assertFalse(siege.fireTurret(gun, 0, this));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> zombie));
        assertTrue(siege.fireTurret(gun, 1, this));
        var shot = shots.getFirst();
        assertEquals(zombie, shot.target().id());
        assertEquals(0, shot.remaining());
        assertEquals(siege.turretAt(gun).orElseThrow().range(), shot.range());
        assertEquals(0, siege.turretAt(gun).orElseThrow().arrows());
        assertFalse(siege.fireTurret(gun, 1, this));
        assertFalse(siege.fireTurret(gun, 100, this));
        assertEquals(1, shots.size());
        assertTrue(health.get(zombie) < 20);
        assertEquals(20, health.get(ordinary));
    }

    @ParameterizedTest
    @CsvSource({"COMMON,12,30", "UNCOMMON,14,25", "RARE,16,20", "EPIC,18,17", "LEGENDARY,20,15"})
    void firstModelChecksRangeAndIntervalIncludingTheExactEdge(GearRarity rarity, int range, int interval) {
        assertTrue(siege.installTurret(player, gun, rarity, 0, () -> true));
        assertEquals(2, siege.loadTurret(player, gun, 2));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> zombie));
        at(zombie, range + .001);
        assertFalse(siege.fireTurret(gun, 0, this));
        at(zombie, range);
        assertTrue(siege.fireTurret(gun, 1, this));
        assertEquals(range, shots.getFirst().range());
        assertEquals(6, shots.getFirst().damage());
        assertFalse(siege.fireTurret(gun, interval, this));
        assertTrue(siege.fireTurret(gun, interval + 1, this));
    }

    @Test
    void aShorterDistanceOutranksTheLowerUuidWhenBothEnemiesAreVisible() {
        var nearest = new UUID(3, 7);
        assertTrue(siege.installTurret(player, gun, COMMON, 0, () -> true));
        assertEquals(2, siege.loadTurret(player, gun, 2));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var ids = List.of(nearest, zombie).iterator();
        assertTrue(siege.deploy(group -> ids.hasNext() ? ids.next() : null));
        at(zombie, 5);
        at(nearest, -4);
        assertTrue(siege.fireTurret(gun, 1, this));
        assertEquals(nearest, shots.getLast().target().id());
        at(zombie, 3);
        assertTrue(siege.fireTurret(gun, 101, this));
        assertEquals(zombie, shots.getLast().target().id());
    }

    @Test
    void coveredMissingAndDeadTargetsNeverConsumeAnArrowAndTiesUseTheSameId() {
        var spider = new UUID(1, 2);
        assertTrue(siege.installTurret(player, gun, COMMON, 0, () -> true));
        assertEquals(3, siege.loadTurret(player, gun, 3));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var ids = List.of(spider, zombie).iterator();
        assertTrue(siege.deploy(group -> ids.hasNext() ? ids.next() : null));
        at(zombie, 5);
        hidden.add(zombie);
        assertFalse(siege.fireTurret(gun, 0, this));
        assertEquals(3, siege.turretAt(gun).orElseThrow().arrows());
        at(spider, 6);
        assertTrue(siege.fireTurret(gun, 1, this));
        assertEquals(spider, shots.getLast().target().id());
        hidden.clear();
        at(zombie, -6);
        assertTrue(siege.fireTurret(gun, 101, this));
        assertEquals(zombie, shots.getLast().target().id());
        assertTrue(siege.enemyDied(zombie, team));
        assertTrue(siege.fireTurret(gun, 201, this));
        assertEquals(spider, shots.getLast().target().id());
        assertEquals(0, shots.getLast().remaining());
    }

    @Test
    void twoWeaponsCanFireTogetherWithOneTeamBonusPerShotAndNoRepeat() {
        var reward = WaveRewards.Bonus.DAMAGE;
        var bonus = new WaveRewards(Map.of(reward, 1), reward, Map.of());
        var game = new Siege(ZOMBIES, new Siege.View(core, 1000, wave, 100, Siege.Stage.PREPARATION,
                Set.of(), Set.of(), 0, Map.of(), bonus, BaseAssets.EMPTY));
        var other = gun.offset(0, 0, 1);
        for (var cell : List.of(gun, other)) {
            assertTrue(game.installTurret(player, cell, COMMON, 0, () -> true));
            assertEquals(2, game.loadTurret(player, cell, 2));
        }
        assertTrue(game.advance(100, team));
        assertTrue(game.deploy(group -> zombie));
        at(zombie, 5);
        for (var cell : game.installedTurrets()) {
            assertTrue(game.fireTurret(cell, 100, this));
            assertFalse(game.fireTurret(cell, 100, this));
            assertEquals(1, game.turretAt(cell).orElseThrow().arrows());
        }
        assertEquals(2, shots.size());
        assertEquals(20 - 2 * Turret.DAMAGE * bonus.attackMultiplier(), health.get(zombie), .00001);
    }

    @Test
    void onlyTheCurrentBaseAcceptsInstallationsAndEveryAvailableCellCanHoldOne() {
        var edge = core.offset(Siege.BASE_RADIUS, 0, 0);
        assertFalse(siege.installTurret(player, edge.offset(0, 1, 0), COMMON, 0, () -> fail()));
        assertFalse(siege.installTurret(player, core, COMMON, 0, () -> fail()));
        assertFalse(new Siege(ZOMBIES).installTurret(player, gun, COMMON, 0, () -> fail()));
        var miner = new Participant(player.id(), Siege.Dimension.MINING, true, false, notice -> {});
        assertFalse(siege.installTurret(miner, gun, COMMON, 0, () -> fail()));
        assertFalse(siege.installTurret(player, gun, COMMON, 0, () -> false));
        assertTrue(siege.turretAt(gun).isEmpty());
        assertTrue(siege.installTurret(player, edge, COMMON, 0, () -> true));
        assertFalse(siege.installTurret(player, edge, COMMON, 0, () -> fail()));
        for (int i = 0; i < 128; i++) {
            assertTrue(siege.installTurret(player, gun.offset(i % 16, 0, i / 16), COMMON, 0, () -> true));
        }
        assertEquals(129, siege.installedTurrets().size());
        assertEquals(0, siege.loadTurret(miner, gun, 5));
        assertEquals(63, siege.loadTurret(player, gun, 63));
        var ally = new Participant(new UUID(2, 2), OVERWORLD, true, false, notice -> {});
        assertEquals(1, siege.loadTurret(ally, gun, 12));
        assertEquals(0, siege.loadTurret(ally, gun, 12));
        assertEquals(64, siege.turretAt(gun).orElseThrow().arrows());
        assertEquals(0, siege.turretAt(edge).orElseThrow().arrows());
    }

    @Test
    void placingInBattleIncludingReinstallationWaitsAndReloadingPreservesTheTimer() {
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> zombie));
        at(zombie, 5);
        assertTrue(siege.installTurret(player, gun, COMMON, 10, () -> true));
        int interval = siege.turretAt(gun).orElseThrow().interval();
        var late = new Participant(new UUID(2, 2), OVERWORLD, true, false, notice -> {});
        assertEquals(0, siege.loadTurret(late, gun, 1));
        assertEquals(1, siege.loadTurret(player, gun, 1));
        assertFalse(siege.fireTurret(gun, 10 + interval - 1, this));
        assertEquals(1, siege.loadTurret(player, gun, 1));
        assertTrue(siege.fireTurret(gun, 10 + interval, this));
        int now = 11 + interval;
        var packed = siege.dismantleTurret(player, gun, false, () -> {
            assertTrue(siege.removeTurret(gun).isEmpty());
            return true;
        }).orElseThrow();
        assertEquals(1, packed.arrows());
        assertEquals(COMMON, packed.item().orElseThrow());
        assertTrue(siege.removeTurret(gun).isEmpty());
        assertTrue(siege.installTurret(player, gun, packed.item().orElseThrow(), now, () -> true));
        assertEquals(1, siege.loadTurret(player, gun, packed.arrows()));
        assertFalse(siege.fireTurret(gun, now + interval - 1, this));
        assertTrue(siege.fireTurret(gun, now + interval, this));
    }

    @Test
    void onlySurvivalDismantlingReturnsTheWeaponAndSpilledArrowsAreNeverRepeated() {
        for (boolean creative : List.of(false, true)) {
            assertTrue(siege.installTurret(player, gun, GearRarity.EPIC, 0, () -> true));
            assertEquals(14, siege.loadTurret(player, gun, 14));
            assertTrue(siege.dismantleTurret(player, gun, creative, () -> false).isEmpty());
            var packed = siege.dismantleTurret(player, gun, creative, () -> {
                assertTrue(siege.dismantleTurret(player, gun, false, () -> fail()).isEmpty());
                assertTrue(siege.removeTurret(gun).isEmpty());
                return true;
            }).orElseThrow();
            assertEquals(14, packed.arrows());
            if (creative) assertTrue(packed.item().isEmpty());
            else assertEquals(GearRarity.EPIC, packed.item().orElseThrow());
            assertTrue(siege.removeTurret(gun).isEmpty());
            assertTrue(siege.dismantleTurret(player, gun, creative, () -> fail()).isEmpty());
        }
        assertTrue(siege.installTurret(player, gun, GearRarity.EPIC, 0, () -> true));
        assertEquals(4, siege.loadTurret(player, gun, 4));
        var breach = siege.removeTurret(gun).orElseThrow();
        assertTrue(breach.item().isEmpty());
        assertEquals(4, breach.arrows());
        assertTrue(siege.removeTurret(gun).isEmpty());
    }

    @Test
    void victoryKeepsTheLoadAndTheNextWaveStartsWithTheWeaponReady() {
        var single = new Wave(1, 1, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
        var game = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, single));
        assertTrue(game.installTurret(player, gun, GearRarity.RARE, 0, () -> true));
        assertEquals(2, game.loadTurret(player, gun, 2));
        assertTrue(game.advance(single.preparationTicks(), team));
        assertTrue(game.deploy(group -> zombie));
        at(zombie, 4);
        assertTrue(game.fireTurret(gun, 500, this));
        assertTrue(game.enemyDied(zombie, team));
        assertEquals(Siege.Outcome.VICTORY, game.finishBattle(team));
        assertFalse(game.fireTurret(gun, 501, this));
        assertEquals(1, game.turretAt(gun).orElseThrow().arrows());
        assertTrue(game.vote(1, player.id(), WaveRewards.Bonus.DAMAGE, team, n -> 0));
        assertTrue(game.renewMine(Set.of(), List.of(),
                n -> new MiningPortals.Platform(new Cell(0, 90, 0), MiningPortalsTest.READY)));
        assertTrue(game.advance(game.view().orElseThrow().ticksLeft(), team));
        var next = new UUID(3, 1);
        assertTrue(game.deploy(group -> next));
        at(next, 5);
        assertTrue(game.fireTurret(gun, 502, this));
        assertEquals(next, shots.getLast().target().id());
        assertEquals(0, shots.getLast().remaining());
        assertTrue(shots.getLast().damage() > shots.getFirst().damage());
    }

    @Test
    void pauseAndDefeatStopFireAndLosingTheBaseAlsoDestroysTheArrows() {
        assertTrue(siege.installTurret(player, gun, COMMON, 0, () -> true));
        assertEquals(2, siege.loadTurret(player, gun, 2));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> zombie));
        at(zombie, 2);
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertFalse(siege.fireTurret(gun, 1, this));
        assertEquals(0, siege.loadTurret(player, gun, 1));
        assertTrue(siege.resume(player.id(), siege.battleId(), team));
        assertTrue(siege.defenderDied(player));
        assertFalse(siege.fireTurret(gun, 1, this));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team, part -> {}, center -> {
            assertTrue(siege.removeTurret(gun).isEmpty());
        }));
        assertTrue(shots.isEmpty());
        assertTrue(siege.installedTurrets().isEmpty());
    }
}
