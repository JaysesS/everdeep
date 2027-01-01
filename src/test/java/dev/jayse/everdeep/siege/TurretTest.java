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
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.GearRarity.COMMON;
import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class TurretTest implements Weapon.Field {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell gun = core.offset(4, 0, 0);
    private final UUID ordinary = new UUID(0, 1);
    private final UUID zombie = new UUID(1, 1);
    private final Participant player = new Participant(new UUID(2, 1), OVERWORLD, true, false, notice -> {});
    private final List<Participant> team = List.of(player);
    private final Wave wave = Wave.announce(1, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Map<UUID, Weapon.Target> mobs = new HashMap<>();
    private final Map<UUID, Double> health = new HashMap<>();
    private final List<Weapon.Shot> shots = new ArrayList<>();
    private final Set<UUID> hidden = new HashSet<>();

    private void at(UUID id, double distance) {
        mobs.put(id, new Weapon.Target(id, gun.x() + .5 + distance, gun.y() + .5, gun.z() + .5));
        health.put(id, 20d);
    }

    @Override public Weapon.Target target(UUID id) { return mobs.get(id); }
    @Override public Projectile.Contact obstruction(Cell origin, Projectile.Path path) {
        return !hidden.isEmpty() && path.to().x() < gun.x() + .5 ? Projectile.Contact.START : null;
    }
    @Override public void fly(Weapon.Kind kind, Projectile.Path path) {}
    @Override public void hit(Weapon.Shot shot) {
        shots.add(shot);
        health.compute(shot.hits().getFirst().id(), (id, value) -> value - shot.damage());
    }

    @Test
    void scenario39OneArrowHitsOnlyTheMoreDistantWaveZombie() {
        assertTrue(siege.installWeapon(player, gun, Weapon.Kind.TURRET, COMMON, 0, () -> true));
        assertEquals(1, siege.loadWeapon(player, gun, Weapon.Kind.TURRET, 1));
        at(ordinary, 2);
        at(zombie, 6);
        assertFalse(siege.fireWeapon(gun, 0, this));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> zombie));
        assertTrue(siege.fireWeapon(gun, 1, this));
        ProjectileTest.land(siege, 1, this);
        var shot = shots.getFirst();
        assertEquals(zombie, shot.hits().getFirst().id());
        assertEquals(0, shot.remaining());
        assertEquals(siege.weaponAt(gun).orElseThrow().range(), shot.range());
        assertEquals(0, siege.weaponAt(gun).orElseThrow().ammo());
        assertFalse(siege.fireWeapon(gun, 1, this));
        assertFalse(siege.fireWeapon(gun, 100, this));
        assertEquals(1, shots.size());
        assertTrue(health.get(zombie) < 20);
        assertEquals(20, health.get(ordinary));
    }

    @ParameterizedTest
    @CsvSource({"COMMON,12,30", "UNCOMMON,14,25", "RARE,16,20", "EPIC,18,17", "LEGENDARY,20,15"})
    void firstModelChecksRangeAndIntervalIncludingTheExactEdge(GearRarity rarity, int range, int interval) {
        assertTrue(siege.installWeapon(player, gun, Weapon.Kind.TURRET, rarity, 0, () -> true));
        assertEquals(2, siege.loadWeapon(player, gun, Weapon.Kind.TURRET, 2));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> zombie));
        at(zombie, range + .001);
        assertFalse(siege.fireWeapon(gun, 0, this));
        at(zombie, range);
        assertTrue(siege.fireWeapon(gun, 1, this));
        ProjectileTest.land(siege, 1, this);
        assertEquals(range, shots.getFirst().range());
        assertEquals(6, shots.getFirst().damage());
        assertFalse(siege.fireWeapon(gun, interval, this));
        assertTrue(siege.fireWeapon(gun, interval + 1, this));
    }

    @Test
    void aShorterDistanceOutranksTheLowerUuidWhenBothEnemiesAreVisible() {
        var nearest = new UUID(3, 7);
        assertTrue(siege.installWeapon(player, gun, Weapon.Kind.TURRET, COMMON, 0, () -> true));
        assertEquals(2, siege.loadWeapon(player, gun, Weapon.Kind.TURRET, 2));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var ids = List.of(nearest, zombie).iterator();
        assertTrue(siege.deploy(group -> ids.hasNext() ? ids.next() : null));
        at(zombie, 5);
        at(nearest, -4);
        assertTrue(siege.fireWeapon(gun, 1, this));
        ProjectileTest.land(siege, 1, this);
        assertEquals(nearest, shots.getLast().hits().getFirst().id());
        at(zombie, 3);
        assertTrue(siege.fireWeapon(gun, 101, this));
        ProjectileTest.land(siege, 101, this);
        assertEquals(zombie, shots.getLast().hits().getFirst().id());
    }

    @Test
    void coveredMissingAndDeadTargetsNeverConsumeAnArrowAndTiesUseTheSameId() {
        var spider = new UUID(1, 2);
        assertTrue(siege.installWeapon(player, gun, Weapon.Kind.TURRET, COMMON, 0, () -> true));
        assertEquals(3, siege.loadWeapon(player, gun, Weapon.Kind.TURRET, 3));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var ids = List.of(spider, zombie).iterator();
        assertTrue(siege.deploy(group -> ids.hasNext() ? ids.next() : null));
        at(zombie, -5);
        hidden.add(zombie);
        assertFalse(siege.fireWeapon(gun, 0, this));
        assertEquals(3, siege.weaponAt(gun).orElseThrow().ammo());
        at(spider, 6);
        assertTrue(siege.fireWeapon(gun, 1, this));
        ProjectileTest.land(siege, 1, this);
        assertEquals(spider, shots.getLast().hits().getFirst().id());
        hidden.clear();
        at(zombie, -6);
        assertTrue(siege.fireWeapon(gun, 101, this));
        ProjectileTest.land(siege, 101, this);
        assertEquals(zombie, shots.getLast().hits().getFirst().id());
        assertTrue(siege.enemyDied(zombie, team));
        assertTrue(siege.fireWeapon(gun, 201, this));
        ProjectileTest.land(siege, 201, this);
        assertEquals(spider, shots.getLast().hits().getFirst().id());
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
            assertTrue(game.installWeapon(player, cell, Weapon.Kind.TURRET, COMMON, 0, () -> true));
            assertEquals(2, game.loadWeapon(player, cell, Weapon.Kind.TURRET, 2));
        }
        assertTrue(game.advance(100, team));
        assertTrue(game.deploy(group -> zombie));
        at(zombie, 5);
        for (var cell : game.installedWeapons()) {
            assertTrue(game.fireWeapon(cell, 100, this));
            assertFalse(game.fireWeapon(cell, 100, this));
            assertEquals(1, game.weaponAt(cell).orElseThrow().ammo());
        }
        ProjectileTest.land(game, 100, this);
        assertEquals(2, shots.size());
        assertEquals(20 - 2 * Weapon.Kind.TURRET.damage * bonus.attackMultiplier(), health.get(zombie), .00001);
    }

    @Test
    void onlyTheCurrentBaseAcceptsInstallationsAndEveryAvailableCellCanHoldOne() {
        var edge = core.offset(Siege.BASE_RADIUS, 0, 0);
        assertFalse(siege.installWeapon(player, edge.offset(0, 1, 0), Weapon.Kind.TURRET, COMMON, 0, () -> fail()));
        assertFalse(siege.installWeapon(player, core, Weapon.Kind.TURRET, COMMON, 0, () -> fail()));
        assertFalse(new Siege(ZOMBIES).installWeapon(player, gun, Weapon.Kind.TURRET, COMMON, 0, () -> fail()));
        var miner = new Participant(player.id(), Siege.Dimension.MINING, true, false, notice -> {});
        assertFalse(siege.installWeapon(miner, gun, Weapon.Kind.TURRET, COMMON, 0, () -> fail()));
        assertFalse(siege.installWeapon(player, gun, Weapon.Kind.TURRET, COMMON, 0, () -> false));
        assertTrue(siege.weaponAt(gun).isEmpty());
        assertTrue(siege.installWeapon(player, edge, Weapon.Kind.TURRET, COMMON, 0, () -> true));
        assertFalse(siege.installWeapon(player, edge, Weapon.Kind.TURRET, COMMON, 0, () -> fail()));
        for (int i = 0; i < 128; i++) {
            assertTrue(siege.installWeapon(player, gun.offset(i % 16, 0, i / 16), Weapon.Kind.TURRET, COMMON, 0, () -> true));
        }
        assertEquals(129, siege.installedWeapons().size());
        assertEquals(0, siege.loadWeapon(miner, gun, Weapon.Kind.TURRET, 5));
        assertEquals(63, siege.loadWeapon(player, gun, Weapon.Kind.TURRET, 63));
        var ally = new Participant(new UUID(2, 2), OVERWORLD, true, false, notice -> {});
        assertEquals(1, siege.loadWeapon(ally, gun, Weapon.Kind.TURRET, 12));
        assertEquals(0, siege.loadWeapon(ally, gun, Weapon.Kind.TURRET, 12));
        assertEquals(64, siege.weaponAt(gun).orElseThrow().ammo());
        assertEquals(0, siege.weaponAt(edge).orElseThrow().ammo());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void placingInBattleIncludingReinstallationWaitsAndReloadingPreservesTheTimer(Weapon.Kind kind) {
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> zombie));
        at(zombie, 5);
        assertTrue(siege.installWeapon(player, gun, kind, COMMON, 10, () -> true));
        int interval = siege.weaponAt(gun).orElseThrow().interval();
        var late = new Participant(new UUID(2, 2), OVERWORLD, true, false, notice -> {});
        assertEquals(0, siege.loadWeapon(late, gun, kind, 1));
        assertEquals(1, siege.loadWeapon(player, gun, kind, 1));
        assertFalse(siege.fireWeapon(gun, 10 + interval - 1, this));
        assertEquals(1, siege.loadWeapon(player, gun, kind, 1));
        assertTrue(siege.fireWeapon(gun, 10 + interval, this));
        int now = 11 + interval;
        var packed = siege.dismantleWeapon(player, gun, kind, false, () -> {
            assertTrue(siege.removeWeapon(gun, kind).isEmpty());
            return true;
        }).orElseThrow();
        assertEquals(1, packed.ammo());
        assertEquals(COMMON, packed.item().orElseThrow());
        assertTrue(siege.removeWeapon(gun, kind).isEmpty());
        assertTrue(siege.installWeapon(player, gun, packed.kind(), packed.item().orElseThrow(), now, () -> true));
        assertEquals(1, siege.loadWeapon(player, gun, kind, packed.ammo()));
        ProjectileTest.land(siege, now, this);
        assertEquals(1, shots.size());
        assertFalse(siege.fireWeapon(gun, now + interval - 1, this));
        assertTrue(siege.fireWeapon(gun, now + interval, this));
        ProjectileTest.land(siege, now + interval, this);
        assertEquals(2, shots.size());
    }

    @Test
    void onlySurvivalDismantlingReturnsTheWeaponAndSpilledArrowsAreNeverRepeated() {
        for (boolean creative : List.of(false, true)) {
            assertTrue(siege.installWeapon(player, gun, Weapon.Kind.TURRET, GearRarity.EPIC, 0, () -> true));
            assertEquals(14, siege.loadWeapon(player, gun, Weapon.Kind.TURRET, 14));
            assertTrue(siege.dismantleWeapon(player, gun, Weapon.Kind.TURRET, creative, () -> false).isEmpty());
            var packed = siege.dismantleWeapon(player, gun, Weapon.Kind.TURRET, creative, () -> {
                assertTrue(siege.dismantleWeapon(player, gun, Weapon.Kind.TURRET, false, () -> fail()).isEmpty());
                assertTrue(siege.removeWeapon(gun, Weapon.Kind.TURRET).isEmpty());
                return true;
            }).orElseThrow();
            assertEquals(14, packed.ammo());
            if (creative) assertTrue(packed.item().isEmpty());
            else assertEquals(GearRarity.EPIC, packed.item().orElseThrow());
            assertTrue(siege.removeWeapon(gun, Weapon.Kind.TURRET).isEmpty());
            assertTrue(siege.dismantleWeapon(player, gun, Weapon.Kind.TURRET, creative, () -> fail()).isEmpty());
        }
        assertTrue(siege.installWeapon(player, gun, Weapon.Kind.TURRET, GearRarity.EPIC, 0, () -> true));
        assertEquals(4, siege.loadWeapon(player, gun, Weapon.Kind.TURRET, 4));
        var breach = siege.removeWeapon(gun, Weapon.Kind.TURRET).orElseThrow();
        assertTrue(breach.item().isEmpty());
        assertEquals(4, breach.ammo());
        assertTrue(siege.removeWeapon(gun, Weapon.Kind.TURRET).isEmpty());
    }

    @Test
    void victoryKeepsTheLoadAndTheNextWaveStartsWithTheWeaponReady() {
        var single = new Wave(1, 1, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
        var game = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, single));
        assertTrue(game.installWeapon(player, gun, Weapon.Kind.TURRET, GearRarity.RARE, 0, () -> true));
        assertEquals(2, game.loadWeapon(player, gun, Weapon.Kind.TURRET, 2));
        assertTrue(game.advance(single.preparationTicks(), team));
        assertTrue(game.deploy(group -> zombie));
        at(zombie, 4);
        assertTrue(game.fireWeapon(gun, 500, this));
        ProjectileTest.land(game, 500, this);
        assertTrue(game.enemyDied(zombie, team));
        assertEquals(Siege.Outcome.VICTORY, game.finishBattle(team));
        assertFalse(game.fireWeapon(gun, 515, this));
        assertEquals(1, game.weaponAt(gun).orElseThrow().ammo());
        assertTrue(game.vote(1, player.id(), WaveRewards.Bonus.DAMAGE, team, n -> 0));
        assertTrue(game.renewMine(Set.of(), List.of(),
                n -> new MiningPortals.Platform(new Cell(0, 90, 0), MiningPortalsTest.READY)));
        assertTrue(game.advance(game.view().orElseThrow().ticksLeft(), team));
        var next = new UUID(3, 1);
        assertTrue(game.deploy(group -> next));
        at(next, 5);
        assertTrue(game.fireWeapon(gun, 516, this));
        ProjectileTest.land(game, 516, this);
        assertEquals(next, shots.getLast().hits().getFirst().id());
        assertEquals(0, shots.getLast().remaining());
        assertTrue(shots.getLast().damage() > shots.getFirst().damage());
    }

    @Test
    void pauseAndDefeatStopFireAndLosingTheBaseAlsoDestroysTheArrows() {
        assertTrue(siege.installWeapon(player, gun, Weapon.Kind.TURRET, COMMON, 0, () -> true));
        assertEquals(2, siege.loadWeapon(player, gun, Weapon.Kind.TURRET, 2));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> zombie));
        at(zombie, 2);
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertFalse(siege.fireWeapon(gun, 1, this));
        assertEquals(0, siege.loadWeapon(player, gun, Weapon.Kind.TURRET, 1));
        assertTrue(siege.resume(player.id(), siege.battleId(), team));
        assertTrue(siege.defenderDied(player));
        assertFalse(siege.fireWeapon(gun, 1, this));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team, part -> {}, center -> {
            assertTrue(siege.removeWeapon(gun, Weapon.Kind.TURRET).isEmpty());
        }));
        assertTrue(shots.isEmpty());
        assertTrue(siege.installedWeapons().isEmpty());
    }
}
