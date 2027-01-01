package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Wave.From.EAST;
import static dev.jayse.everdeep.siege.Wave.From.WEST;
import static dev.jayse.everdeep.siege.Weapon.Kind.PUSHER;
import static org.junit.jupiter.api.Assertions.*;

class PusherTest implements Pusher.Field, Weapon.Field {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell gun = core.offset(4, 0, 0);
    private final UUID first = new UUID(2, 1);
    private final UUID second = new UUID(2, 2);
    private final Participant player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final Participant ally = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(player, ally);
    private final Wave wave = new Wave(1, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 2, Wave.From.NORTH)));
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Map<UUID, Weapon.Target> bodies = new HashMap<>();
    private final Map<UUID, Wave.Rank> ranks = new HashMap<>();
    private final List<Weapon.Target> moves = new ArrayList<>();
    private double free = 10;

    private void at(UUID id, double x, double z) {
        bodies.put(id, new Weapon.Target(id, x, 70.9, z));
    }

    private void start(GearRarity rarity) {
        assertTrue(siege.installWeapon(player, gun, PUSHER, rarity, 0, () -> true));
        assertEquals(0, siege.loadWeapon(ally, gun, PUSHER, 64));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var ids = List.of(second, first).iterator();
        assertTrue(siege.deploy(group -> ids.hasNext() ? ids.next() : null));
    }

    private boolean activate(Cell pos, Wave.From face, long tick) {
        for (long step = Math.max(1, siege.weaponTick() + 1); step <= tick; step++) {
            siege.advanceProjectiles(step, this);
        }
        return siege.pushWeapon(pos, face, tick, this);
    }

    @Override public Projectile.Contact obstruction(Cell pos, Projectile.Path path) { return fail(); }
    @Override public void fly(Weapon.Kind kind, Projectile.Path path) { fail(); }
    @Override public void hit(Weapon.Shot shot) { fail(); }
    @Override public Weapon.Target target(UUID id) { return bodies.get(id); }
    @Override public Wave.Rank rank(UUID id) { return ranks.getOrDefault(id, Wave.Rank.REGULAR); }

    @Override public boolean push(UUID id, double dx, double dz) {
        var from = target(id).center();
        double share = Math.min(1, free / Math.hypot(dx, dz));
        if (share == 0) return false;
        at(id, from.x() + dx * share, from.z() + dz * share);
        moves.add(target(id));
        return true;
    }

    @ParameterizedTest
    @CsvSource({"COMMON,3,50", "UNCOMMON,3.5,46", "RARE,4,42", "EPIC,4.5,38", "LEGENDARY,5,34"})
    void firstModelDistanceAndIntervalByRarity(GearRarity rarity, double blocks, int ticks) {
        start(rarity);
        var weapon = siege.weaponAt(gun).orElseThrow();
        assertEquals(blocks, weapon.pushDistance());
        assertEquals(ticks, weapon.interval());
    }

    @ParameterizedTest
    @EnumSource(GearRarity.class)
    void scenario23OnlyTheFirstWaveEnemyMovesBeforeTheNextInterval(GearRarity rarity) {
        start(rarity);
        var weapon = siege.weaponAt(gun).orElseThrow();
        int ticks = weapon.interval();
        at(first, 1.3, .5);
        at(player.id(), .5, 1.3);
        var ordinary = new UUID(0, 1);
        at(ordinary, 1.3, .4);
        assertTrue(activate(gun, EAST, 1));
        assertEquals(1.3 + weapon.pushDistance(), target(first).center().x(), 1e-8);
        at(second, 1.3, .5);
        assertFalse(activate(gun, EAST, 21));
        assertFalse(activate(gun, EAST, ticks));
        assertEquals(1.3, target(second).center().x());
        assertEquals(1, moves.size());
        assertEquals(.5, target(player.id()).center().x());
        assertEquals(1.3, target(ordinary).center().x());
        assertTrue(activate(gun, EAST, ticks + 1));
        assertEquals(target(first).center(), target(second).center());
        assertEquals(0, siege.weaponAt(gun).orElseThrow().ammo());
        assertEquals(2, moves.size());
    }

    @ParameterizedTest
    @EnumSource(Wave.From.class)
    void onlyContactWithTheFrontFaceCountsAndThePushStopsAtTheObstacle(Wave.From face) {
        start(GearRarity.COMMON);
        at(first, .5 - .8 * face.x, .5 - .8 * face.z);
        at(second, .5 + .8 * face.z, .5 + .8 * face.x);
        assertFalse(activate(gun, face, 1));
        at(first, .5 + 1.5 * face.x, .5 + 1.5 * face.z);
        assertFalse(activate(gun, face, 2));
        at(first, .5 + .8 * face.x, .5 + .8 * face.z);
        free = 0;
        assertFalse(activate(gun, face, 3));
        free = 1.25;
        assertTrue(activate(gun, face, 4));
        var end = target(first).center();
        assertEquals(.5 + 2.05 * face.x, end.x(), 1e-8);
        assertEquals(.5 + 2.05 * face.z, end.z(), 1e-8);
        assertEquals(70.9, end.y());
    }

    @Test
    void theBossIsImmuneAndTheMiniBossMovesLessThanARegularEnemy() {
        start(GearRarity.LEGENDARY);
        at(first, 1.3, .5);
        ranks.put(first, Wave.Rank.BOSS);
        assertFalse(activate(gun, EAST, 1));
        at(second, 1.3, .4);
        ranks.put(second, Wave.Rank.MINI_BOSS);
        assertTrue(activate(gun, EAST, 2));
        assertEquals(1.3, target(first).center().x());
        double moved = target(second).center().x() - 1.3;
        assertTrue(moved > 0 && moved < siege.weaponAt(gun).orElseThrow().pushDistance());
    }

    @ParameterizedTest
    @CsvSource({"COMMON,1.5", "UNCOMMON,1.75", "RARE,2", "EPIC,2.25", "LEGENDARY,2.5"})
    void firstModelHalvesTheDistanceAndProtectsForThreeSeconds(GearRarity rarity, double blocks) {
        start(rarity);
        at(first, 1.3, .5);
        ranks.put(first, Wave.Rank.MINI_BOSS);
        assertTrue(activate(gun, EAST, 1));
        assertEquals(1.3 + blocks, target(first).center().x(), 1e-8);
        assertEquals(60, siege.pushProtection().get(first) - siege.weaponTick());
    }

    @Test
    void chooseOnlyTheNearestEnemyAndDropItsProtectionOnDeath() {
        start(GearRarity.COMMON);
        at(first, 1.4, .5);
        at(second, 1.3, .5);
        assertTrue(activate(gun, EAST, 1));
        assertEquals(second, moves.getFirst().id());
        assertTrue(siege.pushProtection().containsKey(second));
        assertEquals(1, moves.size());
        assertTrue(siege.enemyDied(second, team));
        assertFalse(siege.pushProtection().containsKey(second));
        assertTrue(siege.enemyDied(first, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertTrue(siege.pushProtection().isEmpty());
        assertFalse(activate(gun, EAST, 2));
    }

    @Test
    void twoEquallyCloseUnprotectedEnemiesAreOrderedByUuid() {
        start(GearRarity.COMMON);
        at(first, 1.3, .5);
        at(second, 1.3, .5);
        assertTrue(siege.pushProtection().isEmpty());
        assertTrue(activate(gun, EAST, 1));
        assertEquals(first, moves.getFirst().id());
        assertEquals(1, moves.size());
    }

    @Test
    void onlyABodyOverlappingTheFaceMayBePushed() {
        start(GearRarity.COMMON);
        bodies.put(first, new Weapon.Target(first, 1.3, 71.9, .5));
        bodies.put(second, new Weapon.Target(second, 1.3, 70.9, 1.3));
        assertFalse(activate(gun, EAST, 1));
    }

    @Test
    void firstModelIncludesAGapOfOneEighthBlock() {
        start(GearRarity.COMMON);
        at(first, 1.426, .5);
        assertFalse(activate(gun, EAST, 2));
        at(first, 1.425, .5);
        assertTrue(activate(gun, EAST, 3));
        assertEquals(first, moves.getFirst().id());
    }

    @Test
    void defeatRemovesTheDeviceAndProtectionWithoutASecondDrop() {
        start(GearRarity.COMMON);
        at(first, 1.3, .5);
        assertTrue(activate(gun, EAST, 1));
        assertTrue(siege.defenderDied(player));
        assertTrue(siege.defenderDied(ally));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team, part -> {}, center -> {
            assertTrue(siege.removeWeapon(gun, PUSHER).isEmpty());
            assertTrue(siege.pushProtection().isEmpty());
        }));
        assertTrue(siege.weaponAt(gun).isEmpty());
    }

    @Test
    void oppositePushersShareProtectionForOneEnemyAndItExpires() {
        var opposite = gun.offset(5, 0, 0);
        assertTrue(siege.installWeapon(ally, opposite, PUSHER, GearRarity.COMMON, 0, () -> true));
        start(GearRarity.COMMON);
        at(first, 1.3, .5);
        assertTrue(activate(gun, EAST, 1));
        at(first, 4.7, .5);
        long due = siege.pushProtection().get(first);
        assertTrue(due > siege.weaponTick() + 1);
        assertFalse(activate(opposite, WEST, 1));
        assertFalse(activate(opposite, WEST, due - 1));
        assertTrue(activate(opposite, WEST, due));
        double distance = siege.weaponAt(opposite).orElseThrow().pushDistance();
        assertEquals(4.7 - distance, target(first).center().x(), 1e-8);
        assertEquals(2, moves.size());
    }
}
