package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.ProjectileTest;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import dev.jayse.everdeep.siege.Weapon;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DamageRewardTest {
    private final Cell core = new Cell(0, 68, 0);
    private final UUID one = new UUID(4, 1);
    private final UUID two = new UUID(4, 2);
    private final List<Participant> team = List.of(
            new Participant(one, OVERWORLD, true, false, n -> {}),
            new Participant(two, OVERWORLD, true, false, n -> {}));
    private Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 2, core, ZOMBIES)));

    private List<UUID> fight() {
        if (siege.expeditions().changing()) {
            assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        }
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        var enemies = new ArrayList<UUID>();
        assertTrue(siege.deploy(group -> {
            enemies.add(new UUID(siege.battleId(), enemies.size() + 1));
            return enemies.getLast();
        }));
        return enemies;
    }

    private void earnDamage(List<UUID> enemies) {
        for (var enemy : enemies) assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        int wave = siege.view().orElseThrow().wave().number();
        for (var member : team) {
            assertTrue(siege.vote(wave, member.id(), WaveRewards.Bonus.DAMAGE, team, n -> fail()));
        }
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        siege = SiegeData.load(saved, ZOMBIES).siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.resume(one, siege.battleId(), team));
    }

    @Test
    void firstModelDamageBonusStacksOnceForEachDefenderAndTrapBeforeArmor() {
        for (double multiplier : new double[]{1, 1.1, 1.2}) {
            var enemies = fight();
            var enemy = enemies.getFirst();
            long battle = siege.battleId();
            double hit = 3.75;
            for (var defender : team) {
                assertEquals(hit * multiplier, siege.incomingDamage(battle, enemy, hit, defender.id(), false), 1e-8);
            }
            assertEquals(hit * multiplier, siege.incomingDamage(battle, enemy, hit, null, true), 1e-8);
            assertEquals(hit, siege.incomingDamage(battle, enemy, hit, null, false));
            assertEquals(hit, siege.incomingDamage(battle, enemy, hit, new UUID(42, 0), false));
            assertEquals(hit, siege.incomingDamage(battle - 1, enemy, hit, one, false));
            assertEquals(hit, siege.incomingDamage(battle, new UUID(42, 1), hit, null, true));
            if (multiplier < 1.2) earnDamage(enemies);
        }
    }

    @Test
    void pausedOrDefeatedTeamCannotUseTheRewardAndAnObserverCannotDealBonusDamage() {
        earnDamage(fight());
        var enemy = fight().getFirst();
        long battle = siege.battleId();
        double hit = 7.25;
        assertTrue(siege.incomingDamage(battle, enemy, hit, one, false) > hit);
        assertTrue(siege.incomingDamage(battle, enemy, hit, null, true) > hit);
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertEquals(0, siege.incomingDamage(battle, enemy, hit, null, true));
        assertTrue(siege.resume(one, battle, team));
        assertTrue(siege.defenderDied(team.getFirst()));
        assertEquals(hit, siege.incomingDamage(battle, enemy, hit, one, false));
        assertTrue(siege.incomingDamage(battle, enemy, hit, two, false) > hit);
        assertTrue(siege.defenderDied(team.getLast()));
        assertEquals(hit, siege.incomingDamage(battle, enemy, hit, null, true));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        assertEquals(hit, siege.incomingDamage(battle, enemy, hit, null, true));
        assertEquals(hit, siege.incomingDamage(battle, enemy, hit, two, false));
    }

    @Test
    void aDefendersArrowStillHasItsOwnerWhenTheShooterLogsOut() {
        earnDamage(fight());
        var enemy = fight().getFirst();
        long battle = siege.battleId();
        double before = siege.incomingDamage(battle, enemy, 4, one, false);
        assertTrue(before > 4);
        assertFalse(siege.disconnected(team.getFirst(), List.of(team.getLast())));
        assertEquals(before, siege.incomingDamage(battle, enemy, 4, one, false));
        assertEquals(before, siege.incomingDamage(battle, enemy, 4, two, true));
        assertEquals(4, siege.incomingDamage(battle, enemy, 4, null, false));
    }

    @Test
    void naturalHazardsAndWeaponImpactsCannotTriggerAnotherBonus() {
        for (var type : List.of(DamageTypes.LAVA, DamageTypes.FALL, DamageTypes.CACTUS,
                DamageTypes.CAMPFIRE, DamageTypes.SWEET_BERRY_BUSH, DamageTypes.ON_FIRE)) {
            var source = mock(DamageSource.class);
            when(source.is(type)).thenReturn(true);
            assertFalse(TrapDamage.causedByTrap(null, null, source));
        }
        assertFalse(TrapDamage.causedByTrap(null, null, mock(DamageSource.class)));
    }

    @ParameterizedTest
    @CsvSource({"TURRET,6", "LAUNCHER,5"})
    void firstModelAnImpactAfterReloadHasOneBonusPerWaveTargetAndBothPlayersSeeItsHealth(
            Weapon.Kind kind, double base) {
        var gun = new Cell(4, 68, 0);
        assertTrue(siege.installWeapon(team.getFirst(), gun, kind, GearRarity.COMMON, 0, () -> true));
        for (int reward = 0; reward <= 2; reward++) {
            assertEquals(1, siege.loadWeapon(team.getLast(), gun, kind, 1));
            var enemies = fight();
            var first = enemies.get(0);
            var second = enemies.get(1);
            var ordinary = new UUID(0, 0);
            var targets = Map.of(first, new Weapon.Target(first, 9.5, 68.5, .5),
                    second, new Weapon.Target(second, 9.5, 68.5, 1.5),
                    ordinary, new Weapon.Target(ordinary, 9, 68.5, .5));
            var health = new HashMap<>(Map.of(first, 20f, second, 16f, ordinary, 20f));
            var left = new ArrayList<Component>();
            var right = new ArrayList<Component>();
            var viewers = List.of(new WeaponFire.Viewer(new Vec3(1, 68, 0), left::add),
                    new WeaponFire.Viewer(new Vec3(3, 68, 0), right::add));
            var field = new Weapon.Field() {
                public Weapon.Target target(UUID id) { return targets.get(id); }
                public Projectile.Contact obstruction(Cell origin, Projectile.Path path) { return null; }
                public void fly(Weapon.Kind weapon, Projectile.Path path) {}
                public void hit(Weapon.Shot shot) {
                    WeaponFire.apply(shot, (id, amount) -> {
                        var impact = mock(DamageSource.class);
                        boolean trap = TrapDamage.causedByTrap(null, null, impact);
                        float incoming = (float) siege.incomingDamage(siege.battleId(), id, amount, null, trap);
                        float remaining = health.compute(id, (ignored, hp) -> hp - incoming);
                        return new WeaponFire.Health(Component.literal(id.toString()), remaining);
                    }, viewers);
                }
            };
            assertTrue(siege.fireWeapon(gun, 1, field));
            assertTrue(siege.advanceProjectiles(2, field));
            assertTrue(left.isEmpty());
            var saved = new SiegeData(siege).save(new CompoundTag(), null);
            siege = SiegeData.load(saved, ZOMBIES).siege();
            assertTrue(siege.pauseIfNeeded(List.of()));
            assertTrue(siege.resume(one, siege.battleId(), team));
            ProjectileTest.land(siege, 2, field);
            float hit = (float) (base * (1 + reward * .1));
            assertEquals(20 - hit, health.get(first), 1e-5);
            assertEquals(kind == Weapon.Kind.LAUNCHER ? 16 - hit : 16, health.get(second), 1e-5);
            assertEquals(20, health.get(ordinary));
            assertEquals(1, left.size());
            assertEquals(left, right);
            var name = Component.literal(first.toString());
            int range = siege.weaponAt(gun).orElseThrow().range();
            Component expected;
            if (kind == Weapon.Kind.TURRET) {
                expected = Component.translatable("everdeep.turret.shot", name, health.get(first),
                        Component.translatable("everdeep.turret.ammo", 0, Weapon.CAPACITY), range);
            } else {
                var group = Component.empty().append(Component.translatable("everdeep.launcher.hit", name, health.get(first)))
                        .append(", ").append(Component.translatable("everdeep.launcher.hit",
                                Component.literal(second.toString()), health.get(second)));
                expected = Component.translatable("everdeep.launcher.shot", group,
                        Component.translatable("everdeep.launcher.ammo", 0, Weapon.CAPACITY), range);
            }
            assertEquals(expected, left.getFirst());
            if (reward < 2) earnDamage(enemies);
        }
    }

    @Test
    void onlyTheMarkedDispenserOwnsItsLaunchAndTheProjectileRemembersAfterReload() {
        earnDamage(fight());
        var enemy = fight().getFirst();
        var pos = new BlockPos(2, 68, 0);
        var other = pos.above();
        var arrow = new CompoundTag();
        var ordinary = new CompoundTag();
        var shot = pos.east();
        var dispenser = new BlockSource(null, pos, null, null);
        var natural = new BlockSource(null, other, null, null);
        assertThrows(IllegalStateException.class, () -> TrapDamage.dispense(dispenser, () -> {
            TrapDamage.dispense(natural, () -> {
                TrapDamage.markLaunch(null, other.east(), pos::equals, ordinary);
                return true;
            });
            TrapDamage.markLaunch(null, pos.east(3), cell -> true, ordinary);
            TrapDamage.markLaunch(null, shot, pos::equals, arrow);
            throw new IllegalStateException();
        }));
        TrapDamage.markLaunch(null, shot, pos::equals, ordinary);
        assertFalse(TrapDamage.launchedByTeam(ordinary));
        double base = 4;
        double player = siege.incomingDamage(siege.battleId(), enemy, base, one, false);
        assertTrue(player > base);
        assertEquals(player, siege.incomingDamage(siege.battleId(), enemy, base, null,
                TrapDamage.launchedByTeam(arrow.copy())));
    }
}
