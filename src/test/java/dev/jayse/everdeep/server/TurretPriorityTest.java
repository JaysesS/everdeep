package dev.jayse.everdeep.server;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Research.Technology.*;
import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Weapon.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class TurretPriorityTest implements Weapon.Field {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell first = new Cell(0, 70, 0);
    private final Cell second = new Cell(0, 70, 2);
    private final Participant one = new Participant(new UUID(1, 1), OVERWORLD, true, false, n -> {});
    private final Participant two = new Participant(new UUID(1, 2), OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(one, two);
    private final UUID regular = new UUID(2, 1);
    private final UUID boss = new UUID(2, 2);
    private final UUID mini = new UUID(2, 3);
    private final Map<UUID, Weapon.Target> targets = new HashMap<>();
    private final Map<Cell, UUID> hits = new HashMap<>();
    private final List<Component> left = new ArrayList<>();
    private final List<Component> right = new ArrayList<>();
    private Siege siege;
    private boolean wall;

    @Override public Weapon.Target target(UUID id) { return targets.get(id); }

    @Override public Projectile.Contact obstruction(Cell origin, Projectile.Path path) {
        return wall ? path.entry(6, 69, -1, 7, 72, 1) : null;
    }

    @Override public void fly(Weapon.Kind kind, Projectile.Path path) {}

    @Override public void hit(Weapon.Shot shot) {
        var viewers = List.of(new WeaponFire.Viewer(new Vec3(0, 70, 0), left::add),
                new WeaponFire.Viewer(new Vec3(0, 70, 2), right::add));
        WeaponFire.apply(shot, (id, damage) -> {
            assertNull(hits.put(shot.origin(), id));
            return new WeaponFire.Health(Component.literal(id.toString()), 14);
        }, viewers);
    }

    private void prepare() {
        var wave = new Wave(10, 2, List.of(
                new Wave.Group(Wave.Enemy.BREACH_GOLEM, 1, Wave.From.NORTH, Wave.Rank.BOSS),
                new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH, Wave.Rank.MINI_BOSS),
                new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
        siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave), 2,
                new Siege.History(1, 0, 0, 0, Set.of(), 3), Set.of());
        for (var pos : List.of(first, second)) {
            assertTrue(siege.installWeapon(one, pos, TURRET, GearRarity.COMMON, 0, () -> true));
            assertEquals(2, siege.loadWeapon(one, pos, TURRET, 2));
        }
        targets.put(regular, new Weapon.Target(regular, .5, 70.5, 5.5));
        targets.put(mini, new Weapon.Target(mini, .5, 70.5, 8.5));
        targets.put(boss, new Weapon.Target(boss, 15.5, 70.5, .5));
    }

    private void study(Technology tech) {
        assertTrue(siege.propose(siege.research().revision(), two.id(), tech, team));
        long vote = siege.research().revision();
        for (var player : team) assertTrue(siege.voteResearch(vote, player.id(), true, 1, team));
    }

    private Weapon gun(Cell cell) { return siege.weaponAt(cell).orElseThrow(); }

    private void start() {
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertTrue(siege.deploy(group -> switch (group.rank()) {
            case BOSS -> boss;
            case MINI_BOSS -> mini;
            case REGULAR -> regular;
        }));
    }

    private void reload() {
        siege = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null), ZOMBIES).siege();
    }

    @Test
    void theAllyChangesOnlyOneTurretAndBothSeeDifferentHitsAfterRestoring() {
        prepare();
        assertFalse(siege.setBossPriority(two, first, true));
        study(LONG_SHOT);
        assertFalse(siege.setBossPriority(two, first, true));
        study(GUIDANCE);
        assertTrue(siege.setBossPriority(two, first, true));
        assertFalse(siege.setBossPriority(one, first, true));
        reload();
        assertTrue(gun(first).bossFirst());
        assertFalse(gun(second).bossFirst());
        start();
        reload();
        for (var pos : List.of(first, second)) assertTrue(siege.fireWeapon(pos, 1, this));
        assertTrue(gun(first).bossFirst());
        long due = gun(first).readyAt();
        assertEquals(1, siege.loadWeapon(one, first, TURRET, 1));
        assertTrue(gun(first).bossFirst());
        assertTrue(siege.setBossPriority(one, first, false));
        assertEquals(due, gun(first).readyAt());
        assertFalse(siege.fireWeapon(first, 2, this));
        ProjectileTest.land(siege, 1, this);
        assertEquals(Map.of(first, boss, second, regular), hits);
        assertEquals(2, left.size());
        assertEquals(left, right);
        for (var id : List.of(regular, boss)) {
            assertTrue(left.contains(Component.translatable("everdeep.turret.shot", Component.literal(id.toString()),
                    14f, Component.translatable("everdeep.turret.ammo", 1, Weapon.CAPACITY), siege.weaponRange(gun(first)))));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"hidden", "outside", "gone", "nearbyMini", "noneVisible"})
    void theClosestVisibleOpponentWinsIfTheBossCannotBeTargeted(String scenario) {
        prepare();
        study(LONG_SHOT);
        study(GUIDANCE);
        start();
        assertTrue(siege.setBossPriority(two, first, true));
        switch (scenario) {
            case "hidden" -> wall = true;
            case "outside" -> targets.put(boss, new Weapon.Target(boss, 20.5, 70.5, .5));
            case "gone" -> assertTrue(siege.enemyDied(boss, team));
            case "nearbyMini" -> {
                wall = true;
                targets.put(mini, new Weapon.Target(mini, 2.5, 70.5, 2.5));
            }
            case "noneVisible" -> targets.clear();
        }
        if (targets.isEmpty()) {
            assertFalse(siege.fireWeapon(first, 1, this));
            assertEquals(2, gun(first).ammo());
            return;
        }
        assertTrue(siege.fireWeapon(first, 1, this));
        ProjectileTest.land(siege, 1, this);
        assertEquals(Map.of(first, scenario.equals("nearbyMini") ? mini : regular), hits);
        assertEquals(1, gun(first).ammo());
    }

    @Test
    void crouchingWithEmptyHandsChangesOnlyThisInstallationAndOnlyAfterGuidance() {
        prepare();
        assertEquals(Component.translatable("everdeep.turret.locked"), WeaponBlock.priority(siege, gun(first)));
        assertFalse(WeaponBlock.changePriority(siege, first, two, true, true));
        study(LONG_SHOT);
        study(GUIDANCE);
        assertFalse(WeaponBlock.changePriority(siege, first, two, false, true));
        assertFalse(WeaponBlock.changePriority(siege, first, two, true, false));
        assertTrue(WeaponBlock.changePriority(siege, first, two, true, true));
        assertEquals(Component.translatable("everdeep.turret.boss"), WeaponBlock.priority(siege, gun(first)));
        assertEquals(Component.translatable("everdeep.turret.nearest"), WeaponBlock.priority(siege, gun(second)));
        assertEquals(2, gun(first).ammo());
        assertTrue(WeaponBlock.changePriority(siege, first, one, true, true));
        assertFalse(gun(first).bossFirst());
        assertTrue(siege.setBossPriority(one, first, true));
        assertTrue(siege.dismantleWeapon(two, first, TURRET, false, () -> true).isPresent());
        assertTrue(siege.installWeapon(two, first, TURRET, GearRarity.COMMON, 0, () -> true));
        assertFalse(gun(first).bossFirst());
    }

    @Test
    void launchersSpectatorsLatecomersAndPausedPlayersCannotChangeTheSetting() {
        prepare();
        study(LONG_SHOT);
        study(GUIDANCE);
        var launcher = new Cell(0, 70, 5);
        assertTrue(siege.installWeapon(two, launcher, LAUNCHER, GearRarity.COMMON, 0, () -> true));
        assertFalse(siege.setBossPriority(one, launcher, true));
        assertFalse(siege.setBossPriority(new Participant(two.id(), OVERWORLD, true, true, n -> {}), first, true));
        start();
        var late = new Participant(new UUID(1, 3), OVERWORLD, true, false, n -> {});
        siege.onJoin(late, List.of(one, two, late));
        assertFalse(siege.setBossPriority(late, first, true));
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertFalse(siege.setBossPriority(one, first, true));
        assertFalse(gun(first).bossFirst());
    }
}
