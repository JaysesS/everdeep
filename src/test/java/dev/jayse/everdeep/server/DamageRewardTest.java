package dev.jayse.everdeep.server;

import dev.jayse.everdeep.mixin.ProjectileAccess;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.ReturnPoint;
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
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.extensions.IEntityExtension;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.finishRewards;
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
        reloadAndResume();
    }

    private void reloadAndResume() {
        reloadAndResumeAs(one);
    }

    private void reloadAndResumeAs(UUID defender) {
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        siege = SiegeData.load(saved, ZOMBIES).siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.resume(defender, siege.battleId(), team));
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
            if (multiplier < 1.2) earnDamage(enemies);
        }
    }

    @Test
    void theBonusRequiresBothATeamSourceAndACurrentWaveTarget() {
        earnDamage(fight());
        var enemy = fight().getFirst();
        long battle = siege.battleId();
        double hit = 7.25;
        assertTrue(siege.incomingDamage(battle, enemy, hit, one, false) > hit);
        assertEquals(hit, siege.incomingDamage(battle, enemy, hit, null, false));
        assertEquals(hit, siege.incomingDamage(battle, enemy, hit, new UUID(42, 0), false));
        assertEquals(hit, siege.incomingDamage(battle - 1, enemy, hit, one, false));
        assertEquals(hit, siege.incomingDamage(battle, new UUID(42, 1), hit, null, true));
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
        ProjectileAccess arrow = () -> one;
        assertEquals(before, hit(enemy, TrapDamage.projectile(arrow, new CompoundTag())), 1e-5);
        assertEquals(before, siege.incomingDamage(battle, enemy, 4, two, true));
        assertEquals(4, siege.incomingDamage(battle, enemy, 4, null, false));
    }

    private float hit(UUID target, TrapDamage.Attack source) {
        var event = new LivingIncomingDamageEvent(null, new DamageContainer(mock(DamageSource.class), 4));
        WaveAttack.applyDamage(event, siege, siege.battleId(), target, false, source);
        return event.isCanceled() ? 0 : event.getAmount();
    }

    @Test
    void aDefendersDeathBlocksNewAttacksButCannotDisarmAnAlreadyLitTeamCharge() {
        earnDamage(fight());
        var enemy = fight().getFirst();
        var pos = new BlockPos(2, 68, 0);
        var charge = new CompoundTag();
        var ordinary = new CompoundTag();
        TrapDamage.prime(null, pos, true, one, charge);
        TrapDamage.prime(null, pos.above(), false, one, ordinary);
        var armed = TrapDamage.tnt(charge);
        double boosted = hit(enemy, armed);
        assertTrue(boosted > 4);
        assertTrue(siege.defenderDied(team.getFirst()));
        assertTrue(siege.watchOnly(one));
        assertEquals(0, hit(enemy, TrapDamage.direct(one, false)));
        assertEquals(boosted, hit(enemy, armed));
        assertEquals(4, hit(enemy, TrapDamage.tnt(ordinary)));
        reloadAndResumeAs(two);
        assertTrue(siege.watchOnly(one));
        assertEquals(boosted, hit(enemy, TrapDamage.tnt(charge.copy())));
        assertEquals(4, hit(enemy, TrapDamage.tnt(ordinary.copy())));
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertEquals(0, hit(enemy, armed));
    }

    private CompoundTag shootFromDispenser(BlockPos pos) {
        var source = new BlockSource(null, pos.west(), null, null);
        return TrapDamage.dispense(source, false, () -> {
            var saved = new CompoundTag();
            TrapDamage.markLaunch(null, pos, source.pos()::equals, saved);
            return saved;
        });
    }

    @Test
    void aFireArrowIgnitesTntAfterItsShooterLogsOut() {
        earnDamage(fight());
        var enemy = fight().getFirst();
        var pos = new BlockPos(2, 68, 0);
        var arrow = TrapDamage.projectile(() -> one, new CompoundTag());
        var charge = new CompoundTag();
        assertFalse(siege.disconnected(team.getFirst(), List.of(team.getLast())));
        double arrowDamage = hit(enemy, arrow);
        assertTrue(arrowDamage > 4);
        TrapDamage.ignite(null, pos, false, arrow, () ->
                TrapDamage.prime(null, pos, false, null, charge));
        assertEquals(arrowDamage, hit(enemy, TrapDamage.tnt(charge.copy())));

        var saved = shootFromDispenser(pos);
        var next = new CompoundTag();
        TrapDamage.ignite(null, pos, false, TrapDamage.projectile(() -> null, saved.copy()), () ->
                TrapDamage.prime(null, pos, false, null, next));
        assertEquals(arrowDamage, hit(enemy, TrapDamage.tnt(next.copy())));
    }

    @Test
    void aLegacyMistWithOnlyItsVanillaOwnerStillBelongsToAnOfflineDefender() {
        earnDamage(fight());
        var enemy = fight().getFirst();
        double boosted = siege.incomingDamage(siege.battleId(), enemy, 4, one, false);
        assertTrue(boosted > 4);
        assertFalse(siege.disconnected(team.getFirst(), List.of(team.getLast())));
        var oldCloud = mock(IEntityExtension.class, withSettings().extraInterfaces(ProjectileAccess.class));
        when(oldCloud.getPersistentData()).thenReturn(new CompoundTag());
        when(((ProjectileAccess) oldCloud).everdeep$ownerId()).thenReturn(one, new UUID(88, 42));
        assertEquals(boosted, hit(enemy, TrapDamage.launchSource(oldCloud)), 1e-5);
        assertEquals(4, hit(enemy, TrapDamage.launchSource(oldCloud)));
    }

    @Test
    void theFirstInstantDamageFromAMistRemembersItsDispenserOrShooterAcrossReload() {
        earnDamage(fight());
        var enemies = fight();
        var pos = new BlockPos(2, 68, 0);
        var saved = shootFromDispenser(pos);
        var playerPotion = TrapDamage.projectile(() -> one, new CompoundTag());
        float boosted = hit(enemies.getFirst(), playerPotion);
        assertTrue(boosted > 4);
        assertFalse(siege.disconnected(team.getFirst(), List.of(team.getLast())));
        var fromPlayer = new CompoundTag();
        var fromTrap = new CompoundTag();
        TrapDamage.spill(playerPotion, fromPlayer);
        TrapDamage.spill(TrapDamage.projectile(() -> null, saved.copy()), fromTrap);
        for (var enemy : enemies) {
            assertEquals(boosted, hit(enemy, TrapDamage.projectile(() -> null, fromTrap)));
            assertEquals(boosted, hit(enemy, TrapDamage.projectile(() -> null, fromPlayer)));
            assertEquals(4, hit(enemy, TrapDamage.projectile(() -> null, new CompoundTag())));
        }
        reloadAndResumeAs(two);
        assertEquals(boosted, hit(enemies.getFirst(), TrapDamage.projectile(() -> null, fromPlayer.copy())));
        assertTrue(siege.defenderDied(team.getFirst()));
        assertEquals(4, hit(enemies.getFirst(), TrapDamage.projectile(() -> one, fromPlayer)));
        assertEquals(4, hit(enemies.getFirst(), TrapDamage.projectile(() -> null, fromPlayer.copy())));
        assertEquals(boosted, hit(enemies.getFirst(), TrapDamage.projectile(() -> null, fromTrap.copy())));
    }

    @Test
    void aMarkedChargeKeepsItsOwnBonusAcrossRemovalDuringAChainAndReload() {
        earnDamage(fight());
        var enemy = fight().getFirst();
        var pos = new BlockPos(2, 68, 0);
        var second = new CompoundTag();
        var other = new CompoundTag();
        TrapDamage.chain(null, pos, true, null, () -> {
            // The game has already removed both the block and the construction mark.
            TrapDamage.prime(null, pos.above(), false, null, other);
            TrapDamage.prime(null, pos, false, null, second);
        });
        double defenderDamage = siege.incomingDamage(siege.battleId(), enemy, 4, one, false);
        assertTrue(defenderDamage > 4);
        assertEquals(defenderDamage, hit(enemy, TrapDamage.tnt(second.copy())), 1e-5);
        assertEquals(4, hit(enemy, TrapDamage.tnt(other)));
        var later = new CompoundTag();
        TrapDamage.prime(null, pos, false, null, later);
        assertEquals(4, hit(enemy, TrapDamage.tnt(later)));
    }

    @Test
    void aReloadedUnmarkedChargeAndItsChainRememberTheDefenderWhoLitIt() {
        earnDamage(fight());
        var enemy = fight().getFirst();
        var pos = new BlockPos(2, 68, 0);
        var first = new CompoundTag();
        TrapDamage.prime(null, pos, false, one, first);
        var loaded = TrapDamage.tnt(first.copy());
        double defenderDamage = siege.incomingDamage(siege.battleId(), enemy, 4, one, false);
        assertTrue(defenderDamage > 4);
        assertEquals(defenderDamage, hit(enemy, loaded), 1e-5);
        var second = new CompoundTag();
        TrapDamage.chain(null, pos.above(), false, loaded.attacker(), () ->
                TrapDamage.prime(null, pos.above(), false, null, second));
        assertEquals(defenderDamage, hit(enemy, TrapDamage.tnt(second.copy())), 1e-5);
        assertTrue(siege.defenderDied(team.getFirst()));
        assertEquals(4, hit(enemy, loaded));
        assertEquals(4, hit(enemy, TrapDamage.tnt(second)));
        var marked = new CompoundTag();
        TrapDamage.prime(null, pos, true, one, marked);
        assertEquals(defenderDamage, hit(enemy, TrapDamage.tnt(marked.copy())), 1e-5);
    }

    @Test
    void naturalHazardsAndWeaponImpactsCannotTriggerAnotherBonus() {
        for (var type : List.of(DamageTypes.LAVA, DamageTypes.FALL, DamageTypes.CACTUS,
                DamageTypes.CAMPFIRE, DamageTypes.SWEET_BERRY_BUSH, DamageTypes.ON_FIRE)) {
            var source = mock(DamageSource.class);
            when(source.is(type)).thenReturn(true);
            assertFalse(TrapDamage.source(null, null, source).trap());
        }
        assertFalse(TrapDamage.source(null, null, mock(DamageSource.class)).trap());
    }

    private void beginAgain() {
        for (var member : team) assertTrue(siege.defenderDied(member));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        siege = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null), ZOMBIES).siege();
        for (var member : team) {
            assertTrue(siege.returnAfterDefeat(member.id(), null, core,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        }
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        var target = new Siege.Target(core, new Cell(0, 67, 0));
        finishRewards(siege, team);
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        }, team));
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void eachWaveTargetAndBothViewersSeeOneBonusUntilTheNextSiege(Weapon.Kind kind) {
        var gun = new Cell(4, 68, 0);
        float base = 0;
        for (int round = 0; round <= 3; round++) {
            int reward = round == 3 ? 0 : round;
            if (reward == 0) {
                assertTrue(siege.installWeapon(team.getFirst(), gun, kind, GearRarity.COMMON, 0, () -> true));
            }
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
                        boolean trap = TrapDamage.source(null, null, impact).trap();
                        float incoming = (float) siege.incomingDamage(siege.battleId(), id, amount, null, trap);
                        float remaining = health.compute(id, (ignored, hp) -> hp - incoming);
                        return new WeaponFire.Health(Component.literal(id.toString()), remaining);
                    }, viewers);
                }
            };
            assertTrue(siege.fireWeapon(gun, 1, field));
            assertTrue(siege.advanceProjectiles(2, field));
            assertTrue(left.isEmpty());
            reloadAndResume();
            ProjectileTest.land(siege, 2, field);
            if (base == 0) {
                base = 20 - health.get(first);
                assertTrue(base > 0);
            }
            float hit = (float) siege.incomingDamage(siege.battleId(), first, base, one, false);
            if (reward == 0) assertEquals(base, hit);
            else assertTrue(hit > base);
            assertEquals(hit, siege.incomingDamage(siege.battleId(), first, base, two, false), 1e-5);
            assertEquals(hit, siege.incomingDamage(siege.battleId(), first, base, null, true), 1e-5);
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
            if (reward == 2) beginAgain();
            else if (round < 2) earnDamage(enemies);
        }
    }

    @Test
    void aDispensedTntItemAndAnIgnitedBlockInTheSameCellAreDifferentCharges() {
        earnDamage(fight());
        var enemy = fight().getFirst();
        var pos = new BlockPos(2, 68, 0);
        var source = new BlockSource(null, pos.west(), null, null);
        float boosted = hit(enemy, TrapDamage.direct(one, false));
        assertTrue(boosted > 4);
        for (boolean item : List.of(false, true)) {
            for (boolean markedBlock : List.of(false, true)) {
                for (boolean markedDispenser : List.of(false, true)) {
                    var charge = TrapDamage.dispense(source, item, () -> {
                        var saved = new CompoundTag();
                        TrapDamage.prime(null, pos, markedBlock, null, saved);
                        TrapDamage.markLaunch(null, pos, sourcePos -> markedDispenser, saved);
                        return saved;
                    });
                    float expected = markedDispenser || !item && markedBlock ? boosted : 4;
                    assertEquals(expected, hit(enemy, TrapDamage.tnt(charge)));
                    assertEquals(expected, hit(enemy, TrapDamage.tnt(charge.copy())));
                }
            }
        }
        var standing = new CompoundTag();
        TrapDamage.prime(null, pos, true, null, standing);
        assertEquals(boosted, hit(enemy, TrapDamage.tnt(standing)));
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
        assertThrows(IllegalStateException.class, () -> TrapDamage.dispense(dispenser, false, () -> {
            TrapDamage.dispense(natural, false, () -> {
                TrapDamage.markLaunch(null, other.east(), pos::equals, ordinary);
                return true;
            });
            TrapDamage.markLaunch(null, pos.east(3), cell -> true, ordinary);
            TrapDamage.markLaunch(null, shot, pos::equals, arrow);
            throw new IllegalStateException();
        }));
        TrapDamage.markLaunch(null, shot, pos::equals, ordinary);
        assertEquals(4, hit(enemy, TrapDamage.projectile(() -> null, ordinary)));
        double base = 4;
        double defenderDamage = siege.incomingDamage(siege.battleId(), enemy, base, one, false);
        assertTrue(defenderDamage > base);
        assertEquals(defenderDamage, hit(enemy, TrapDamage.projectile(() -> null, arrow.copy())), 1e-5);
        assertEquals(defenderDamage, hit(enemy, TrapDamage.projectile(() -> new UUID(42, 0), arrow.copy())), 1e-5);
    }
}
