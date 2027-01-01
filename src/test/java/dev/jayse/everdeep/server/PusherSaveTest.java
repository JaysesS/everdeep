package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.Pusher;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Wave.From.EAST;
import static dev.jayse.everdeep.siege.Wave.From.WEST;
import static dev.jayse.everdeep.siege.Weapon.Kind.PUSHER;
import static org.junit.jupiter.api.Assertions.*;

class PusherSaveTest implements Pusher.Field, Weapon.Field {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell left = new Cell(0, 70, 0);
    private final Cell right = new Cell(5, 70, 0);
    private final UUID enemy = new UUID(2, 1);
    private final Participant player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(player);
    private final Wave wave = Wave.announce(1, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private double x = 1.3;
    private int pushes;

    @Override public Weapon.Target target(UUID id) { return new Weapon.Target(id, x, 70.9, .5); }
    @Override public Wave.Rank rank(UUID id) { return Wave.Rank.REGULAR; }
    @Override public boolean push(UUID id, double dx, double dz) {
        assertEquals(enemy, id);
        x += dx;
        pushes++;
        return true;
    }
    @Override public Projectile.Contact obstruction(Cell pos, Projectile.Path path) { return fail(); }
    @Override public void fly(Weapon.Kind kind, Projectile.Path path) { fail(); }
    @Override public void hit(Weapon.Shot shot) { fail(); }

    private void start() {
        assertTrue(siege.installWeapon(player, left, PUSHER, GearRarity.COMMON, 0, () -> true));
        assertTrue(siege.installWeapon(player, right, PUSHER, GearRarity.RARE, 0, () -> true));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> enemy));
        siege.advanceProjectiles(100, this);
        assertFalse(siege.fireWeapon(left, 100, this));
        assertTrue(siege.pushWeapon(left, EAST, 100, this));
        assertEquals(1.3 + siege.weaponAt(left).orElseThrow().pushDistance(), x, 1e-8);
        x = 4.7;
    }

    private SiegeData savePaused(long time) {
        assertTrue(siege.pauseIfNeeded(List.of()));
        var tag = new SiegeData(siege).save(new CompoundTag(), null);
        return SiegeData.load(tag, ZOMBIES, time);
    }

    @Test
    void firstModelAlsoProtectsARegularZombieForSixtyTicks() {
        start();
        assertEquals(60, siege.pushProtection().get(enemy) - siege.weaponTick());
    }

    @ParameterizedTest
    @CsvSource({"100,0", "100,40", "10,0", "500,30"})
    void protectionIsSharedThroughTwoLoadsAndWaitingForTheDefenceArea(long time, int delay) {
        start();
        long duration = siege.pushProtection().get(enemy) - siege.weaponTick();
        assertTrue(duration > 1);
        var data = savePaused(time);
        assertFalse(data.siege().pushWeapon(right, WEST, time + duration + 1, this));
        assertTrue(data.siege().resume(player.id(), data.siege().battleId(), team));
        for (long tick = time + 1; tick <= time + delay; tick++) {
            assertFalse(WeaponFire.beginTick(data, tick, this, (a, b) -> false, pos -> PUSHER));
        }
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES, time + delay);
        var game = data.siege();
        assertEquals(GearRarity.RARE, game.weaponAt(right).orElseThrow().rarity());
        assertEquals(0, game.weaponAt(left).orElseThrow().ammo());
        for (int step = 1; step <= duration; step++) {
            long tick = time + delay + step;
            assertTrue(WeaponFire.beginTick(data, tick, this, (a, b) -> true, pos -> PUSHER));
            assertEquals(step == duration, game.pushWeapon(right, WEST, tick, this));
        }
        assertEquals(2, pushes);
        assertEquals(4.7 - game.weaponAt(right).orElseThrow().pushDistance(), x, 1e-8);
    }

    @Test
    void movingTheBlockAndReloadingPreserveItsRarityAndThePlacementInterval() {
        start();
        var packed = siege.dismantleWeapon(player, right, PUSHER, false, () -> true).orElseThrow();
        assertEquals(0, packed.ammo());
        long movedAt = siege.pushProtection().get(enemy);
        for (long tick = siege.weaponTick() + 1; tick <= movedAt; tick++) siege.advanceProjectiles(tick, this);
        assertFalse(siege.pushProtection().containsKey(enemy));
        var other = new Cell(6, 70, 0);
        assertTrue(siege.installWeapon(player, other, PUSHER, packed.item().orElseThrow(), movedAt, () -> true));
        x = 5.7;
        var data = savePaused(movedAt);
        var game = data.siege();
        assertTrue(game.resume(player.id(), game.battleId(), team));
        assertTrue(game.weaponAt(right).isEmpty());
        var restored = game.weaponAt(other).orElseThrow();
        assertEquals(GearRarity.RARE, restored.rarity());
        int interval = restored.interval();
        for (long step = 1; step <= interval; step++) {
            long tick = movedAt + step;
            assertTrue(WeaponFire.beginTick(data, tick, this, (a, b) -> true, pos -> PUSHER));
            assertEquals(step == interval, game.pushWeapon(other, WEST, tick, this));
        }
        assertEquals(5.7 - restored.pushDistance(), x, 1e-8);
        var debris = game.removeWeapon(other, PUSHER).orElseThrow();
        assertTrue(debris.item().isEmpty());
        assertEquals(0, debris.ammo());
    }
}
