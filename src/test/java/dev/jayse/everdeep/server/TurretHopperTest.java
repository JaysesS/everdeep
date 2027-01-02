package dev.jayse.everdeep.server;

import dev.jayse.everdeep.gear.WeaponItem;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.ProjectileTest;
import dev.jayse.everdeep.siege.Research.Technology;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Research.Technology.*;
import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Weapon.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class TurretHopperTest implements Weapon.Field {
    private static final TurretHopper.Offer ARROW = new TurretHopper.Offer(0, true, true, 1);
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell gun = new Cell(0, 70, 0);
    private final Participant one = new Participant(new UUID(1, 1), OVERWORLD, true, false, n -> {});
    private final Participant two = new Participant(new UUID(1, 2), OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(one, two);
    private final List<Component> left = new ArrayList<>();
    private final List<Component> right = new ArrayList<>();
    private final Wave wave = Wave.announce(1, 2, core, ZOMBIES);
    private Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave), 2,
            new Siege.History(1, 0, 0, 0, Set.of(), 4), Set.of());
    private SiegeData data = new SiegeData(siege);
    private int hopper = 8;
    private final Weapon.Target enemy = new Weapon.Target(new UUID(2, 1), 6.5, 70.5, .5);

    @Override public Weapon.Target target(UUID id) { return enemy.id().equals(id) ? enemy : null; }
    @Override public Projectile.Contact obstruction(Cell origin, Projectile.Path path) { return null; }
    @Override public void fly(Weapon.Kind kind, Projectile.Path path) {}
    @Override public void hit(Weapon.Shot shot) {
        var viewers = List.of(new WeaponFire.Viewer(new Vec3(0, 70, 1), left::add),
                new WeaponFire.Viewer(new Vec3(2, 70, 2), right::add));
        WeaponFire.apply(shot, (id, damage) -> {
            assertEquals(enemy.id(), id);
            return new WeaponFire.Health(Component.literal("A"), 14);
        }, viewers);
    }

    @BeforeEach
    void install() {
        assertTrue(siege.installWeapon(one, gun, TURRET, GearRarity.COMMON, 0, () -> true));
    }

    private void study(Technology tech) {
        assertTrue(siege.propose(siege.research().revision(), two.id(), tech, team));
        long vote = siege.research().revision();
        for (var player : team) assertTrue(siege.voteResearch(vote, player.id(), true, 1, team));
    }

    private void enable() {
        study(FORTIFICATION);
        study(LONG_SHOT);
        study(ARROW_FEED);
    }

    private Weapon weapon() { return siege.weaponAt(gun).orElseThrow(); }

    private void transfer(int expected) {
        int initial = weapon().ammo();
        assertTrue(hopper > 0);
        assertEquals(1 - expected, ARROW.remainder(data, gun, true));
        assertEquals(initial, weapon().ammo());
        hopper--;
        int remainder = ARROW.remainder(data, gun, false);
        assertEquals(1 - expected, remainder);
        hopper += remainder;
        assertEquals(initial + expected, weapon().ammo());
    }

    @Test
    void shootingIsTheOnlyLossAndRefillingNeverResetsTheDelay() {
        transfer(0);
        study(LONG_SHOT);
        transfer(0);
        study(FORTIFICATION);
        transfer(0);
        study(ARROW_FEED);
        data.setDirty(false);
        transfer(1);
        assertTrue(data.isDirty());
        assertEquals(7, hopper);
        assertEquals(Component.translatable("everdeep.turret.ammo", 1, Weapon.CAPACITY), WeaponItem.ammo(weapon()));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertFalse(siege.fireWeapon(gun, 1, this));
        assertTrue(siege.deploy(g -> enemy.id()));
        assertTrue(siege.fireWeapon(gun, 1, this));
        long due = weapon().readyAt();
        assertEquals(0, weapon().ammo());
        transfer(1);
        assertEquals(6, hopper);
        assertEquals(due, weapon().readyAt());
        assertEquals(7, hopper + weapon().ammo());
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        siege = data.siege();
        for (long tick = 2; tick < due; tick++) {
            siege.advanceProjectiles(tick, this);
            assertFalse(siege.fireWeapon(gun, tick, this));
        }
        assertEquals(List.of(Component.translatable("everdeep.turret.shot", Component.literal("A"), 14f,
                Component.translatable("everdeep.turret.ammo", 0, Weapon.CAPACITY), siege.weaponRange(weapon()))), left);
        assertEquals(left, right);
        siege.advanceProjectiles(due, this);
        assertTrue(siege.fireWeapon(gun, due, this));
        ProjectileTest.land(siege, due, this);
        assertEquals(6, hopper + weapon().ammo());
        assertEquals(2, left.size());
        transfer(1);
        assertEquals(6, hopper + weapon().ammo());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void manualAndAutomaticLoadingShareTheLastSpaceEvenAfterSimulation(boolean manualFirst) {
        assertEquals(63, siege.loadWeapon(one, gun, TURRET, 63));
        enable();
        assertEquals(0, ARROW.remainder(data, gun, true));
        int inHand = 1;
        if (manualFirst) inHand -= siege.loadWeapon(two, gun, TURRET, 1);
        transfer(manualFirst ? 0 : 1);
        if (!manualFirst) inHand -= siege.loadWeapon(two, gun, TURRET, 1);
        assertEquals(64, weapon().ammo());
        transfer(0);
        assertEquals(72, inHand + hopper + weapon().ammo());
    }

    @Test
    void aFullPausedWrongOrMissingDestinationNeverConsumesAnArrow() {
        enable();
        for (var rejected : List.of(new TurretHopper.Offer(0, false, true, 3),
                new TurretHopper.Offer(0, true, false, 7), new TurretHopper.Offer(1, true, true, 12))) {
            assertEquals(rejected.count(), rejected.remainder(data, gun, true));
            assertEquals(rejected.count(), rejected.remainder(data, gun, false));
        }
        assertEquals(0, weapon().ammo());
        assertTrue(siege.pauseIfNeeded(List.of()));
        transfer(0);
        assertTrue(siege.resume(one.id(), siege.battleId(), team));
        assertEquals(26, new TurretHopper.Offer(0, true, true, 90).remainder(data, gun, false));
        transfer(0);
        assertEquals(64, siege.removeWeapon(gun, TURRET).orElseThrow().ammo());
        assertEquals(1, ARROW.remainder(data, gun, false));
        assertTrue(siege.installWeapon(one, gun, LAUNCHER, GearRarity.COMMON, 0, () -> true));
        assertEquals(1, ARROW.remainder(data, gun, false));
        assertEquals(0, weapon().ammo());
    }

    @Test
    void aPickupHopperBelowCanStillCollectLooseItems() {
        assertFalse(TurretHopper.supplies(SiegeData.pos(gun), Direction.DOWN, source -> Direction.DOWN));
    }

    @Test
    void aDropperKeepsVanillaHandlingWhenNeighborsChange() {
        var pos = SiegeData.pos(gun);
        var hoppers = new java.util.HashMap<BlockPos, Direction>();
        assertFalse(TurretHopper.supplies(pos, null, hoppers::get));
        for (var side : Direction.values()) {
            if (side == Direction.DOWN) continue;
            var adjacent = pos.relative(side);
            assertFalse(TurretHopper.supplies(pos, side, hoppers::get));
            hoppers.put(adjacent, side.getOpposite());
            assertTrue(TurretHopper.supplies(pos, side, hoppers::get));
            hoppers.put(adjacent, side == Direction.UP ? Direction.NORTH : Direction.DOWN);
            assertFalse(TurretHopper.supplies(pos, side, hoppers::get));
            hoppers.remove(adjacent);
            assertFalse(TurretHopper.supplies(pos, side, hoppers::get));
        }
    }

    @Test
    void onlyAnEnabledHopperFacingTheTurretCanSupplyIt() {
        for (var side : Direction.values()) {
            for (var output : Direction.values()) {
                if (output == Direction.UP) continue;
                assertEquals(output == side.getOpposite(), TurretHopper.supplies(SiegeData.pos(gun), side,
                        source -> TurretHopper.output(output, true)));
                assertFalse(TurretHopper.supplies(SiegeData.pos(gun), side, source -> TurretHopper.output(output, false)));
            }
        }
    }

    @Test
    void simulationsDoNotSpendArrowsOrDirtyTheSaveAndADismantledTurretCannotBeRefilled() {
        enable();
        data.setDirty(false);
        assertEquals(0, ARROW.remainder(data, gun, true));
        assertEquals(1, new TurretHopper.Offer(0, false, true, 1).remainder(data, gun, false));
        assertFalse(data.isDirty());
        transfer(1);
        assertTrue(siege.dismantleWeapon(two, gun, TURRET, false, () -> {
            transfer(0);
            return true;
        }).filter(salvage -> salvage.ammo() == 1).isPresent());
        assertEquals(7, hopper);
        assertEquals(1, ARROW.remainder(data, gun, false));
    }
}
