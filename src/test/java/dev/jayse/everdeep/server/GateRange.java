package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

final class GateRange implements Weapon.Field {
    enum Conditions { EXAMPLE, ARMORED, ARMORED_WITH_MISSES }

    enum Lane {
        ARROWS(0, -12), STONES(0, 12), SWORD(-17, 0);

        final Cell origin;
        Lane(int x, int z) {
            origin = new Cell(x, 70, z);
        }
    }

    private static final DamageSource UNENCHANTED = mock(DamageSource.class);

    record Result(int arrows, int stones, int kills, double healthLost, int firstDeath, int misses,
                  int survivors, int active, int targets) {}

    private final List<Participant.Notice> home = new ArrayList<>();
    private final List<Participant.Notice> away = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, home::add),
            new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, away::add));
    private final List<Component> left = new ArrayList<>();
    private final List<Component> right = new ArrayList<>();
    private final List<WeaponFire.Viewer> viewers = List.of(new WeaponFire.Viewer(new Vec3(-16.5, 70, .5), left::add),
            new WeaponFire.Viewer(new Vec3(1, 70, 0), right::add));
    private final ArrayDeque<UUID> waiting = new ArrayDeque<>();
    private final Map<Lane, List<UUID>> groups = new EnumMap<>(Lane.class);
    private final Map<UUID, Weapon.Target> exposed = new HashMap<>();
    private final Map<UUID, Float> health = new HashMap<>();
    private final Siege siege;
    private final int density;
    private final Wave wave;
    private int tick;
    private int firstDeath = -1;
    private int kills;
    private int misses;
    private Conditions conditions;

    GateRange(int number, int density, GearRarity rarity, Lane... lanes) {
        this.density = density;
        var core = new Cell(-4, 70, 0);
        wave = Wave.announce(number, team.size(), core, ZOMBIES);
        assertEquals(Wave.Enemy.BREACH_GOLEM, wave.groups().getFirst().enemy());
        siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        for (var lane : lanes) {
            groups.put(lane, new ArrayList<>());
            if (lane == Lane.SWORD) continue;
            var kind = lane == Lane.ARROWS ? Weapon.Kind.TURRET : Weapon.Kind.LAUNCHER;
            assertTrue(siege.installWeapon(team.getFirst(), lane.origin, kind, rarity, 0, () -> true));
            assertEquals(64, siege.loadWeapon(team.getLast(), lane.origin, kind, 64));
        }
        assertTrue(siege.advance(wave.preparationTicks(), team));
    }

    int zombies() {
        return wave.count() - 1;
    }

    Result fight(Conditions conditions) {
        this.conditions = conditions;
        for (tick = 0; tick < 600; tick++) {
            siege.deploy(group -> {
                if (group.rank() == Wave.Rank.BOSS) return new UUID(2, 0);
                assertEquals(Wave.Enemy.ZOMBIE, group.enemy());
                var id = new UUID(2, health.size() + 1);
                waiting.add(id);
                health.put(id, 20f);
                return id;
            });
            assertEquals(Math.min(100, wave.count() - kills), siege.view().orElseThrow().enemies().size());
            groups.forEach(this::admit);
            siege.advanceProjectiles(tick, this);
            for (var lane : groups.keySet()) {
                if (lane == Lane.SWORD) {
                    if (tick % 13 == 0) swing();
                } else {
                    boolean fired = siege.fireWeapon(lane.origin, tick, this);
                    if (tick == 0) assertTrue(fired);
                    if (fired && dodges(spent(lane))) sidestep(lane, 4);
                }
            }
        }
        var state = siege.view().orElseThrow();
        assertTrue(siege.projectiles().isEmpty());
        assertTrue(state.enemies().contains(new UUID(2, 0)));
        assertEquals(wave.count() - kills, state.remaining());
        assertEquals(home, away);
        assertEquals(state.remaining(), home.getLast().view().remaining());
        assertEquals(left, right);
        int arrows = spent(Lane.ARROWS);
        int stones = spent(Lane.STONES);
        assertEquals(arrows + stones, left.size());
        double lost = health.values().stream().mapToDouble(hp -> 20 - hp).sum();
        int targets = (int) health.values().stream().filter(hp -> hp < 20).count();
        return new Result(arrows, stones, kills, lost, firstDeath, misses,
                state.remaining() - 1, state.enemies().size() - 1, targets);
    }

    private int spent(Lane lane) {
        return siege.weaponAt(lane.origin).map(weapon -> 64 - weapon.ammo()).orElse(0);
    }

    // Only the front group is in the opening. The next group waits outside the line of fire.
    private void admit(Lane lane, List<UUID> group) {
        if (!group.isEmpty() || waiting.size() < density) return;
        for (int i = 0; i < density; i++) {
            var id = waiting.remove();
            group.add(id);
            double offset = switch (i) { case 1 -> -.7; case 2 -> .7; default -> 0; };
            double x = lane == Lane.SWORD ? -18.5 : 6.5;
            exposed.put(id, new Weapon.Target(id, x, 70.975, lane.origin.z() + .5 + offset, .3, .975, .3));
        }
    }

    private boolean dodges(int attack) {
        return conditions == Conditions.ARMORED_WITH_MISSES && attack % 5 == 0;
    }

    private void sidestep(Lane lane, double dz) {
        for (var id : groups.get(lane)) {
            var p = target(id).center();
            exposed.put(id, new Weapon.Target(id, p.x(), p.y(), p.z() + dz, .3, .975, .3));
        }
    }

    private void swing() {
        var group = List.copyOf(groups.get(Lane.SWORD));
        var player = viewers.getFirst().position();
        if (dodges(tick / 13 + 1)) sidestep(Lane.SWORD, 4);
        var primary = target(group.getFirst()).center();
        if (player.distanceToSqr(primary.x(), 70, primary.z()) >= 9) {
            misses++;
            sidestep(Lane.SWORD, -4);
            return;
        }
        for (var id : group) {
            var p = target(id).center();
            assertTrue(player.distanceToSqr(p.x(), 70, p.z()) < 9);
            assertTrue(Math.abs(primary.z() - p.z()) < 1.6);
            // Fully charged iron sword, no enchantments, stationary sweep on nearby targets.
            double amount = siege.damageToEnemy(id, id.equals(group.getFirst()) ? 6 : 1);
            hurt(Lane.SWORD, id, (float) amount);
        }
    }

    @Override public Weapon.Target target(UUID id) { return exposed.get(id); }
    @Override public Projectile.Contact obstruction(Cell source, Projectile.Path path) { return null; }
    @Override public void fly(Weapon.Kind weapon, Projectile.Path segment) {}

    @Override public void hit(Weapon.Shot shot) {
        var lane = shot.kind() == Weapon.Kind.TURRET ? Lane.ARROWS : Lane.STONES;
        assertEquals(lane.origin, shot.origin());
        assertEquals(spent(lane), 64 - shot.remaining());
        if (shot.hits().isEmpty()) {
            misses++;
            assertTrue(dodges(spent(lane)));
            assertFalse(shot.blocked());
            for (var id : groups.get(lane)) {
                assertTrue(target(id).center().z() > lane.origin.z() + .5 + 2);
            }
            sidestep(lane, -4);
        } else {
            var contact = shot.hits().getFirst();
            assertEquals(contact.min().x(), shot.point().x(), 1e-8);
            for (var target : shot.hits()) {
                assertEquals(exposed.get(target.id()), target);
                assertTrue(Math.abs(target.center().z() - lane.origin.z() - .5) <= .701);
            }
        }
        WeaponFire.apply(shot, (id, amount) -> {
            assertTrue(groups.get(lane).contains(id));
            // The worked example assumes three arrows or four stones, independently of live damage.
            if (conditions == Conditions.EXAMPLE) amount = lane == Lane.ARROWS ? 7 : 5;
            return hurt(lane, id, amount);
        }, viewers);
        checkMessage(shot, lane);
    }

    private void checkMessage(Weapon.Shot shot, Lane lane) {
        var message = assertInstanceOf(TranslatableContents.class, left.getLast().getContents());
        Object[] args = message.getArgs();
        if (shot.hits().isEmpty()) {
            assertEquals("everdeep.weapon.miss", message.getKey());
        } else if (lane == Lane.ARROWS) {
            var id = shot.hits().getFirst().id();
            assertEquals(Component.literal(id.toString()), args[0]);
            assertEquals(health.get(id), args[1]);
        } else {
            var shown = ((Component) args[0]).getSiblings();
            assertEquals(2 * shot.hits().size() - 1, shown.size());
            for (int i = 0; i < shot.hits().size(); i++) {
                var id = shot.hits().get(i).id();
                assertEquals(Component.translatable("everdeep.launcher.hit",
                        Component.literal(id.toString()), health.get(id)), shown.get(2 * i));
            }
        }
        var ammo = assertInstanceOf(Component.class, args[args.length - 2]);
        var displayed = assertInstanceOf(TranslatableContents.class, ammo.getContents());
        assertEquals(64 - spent(lane), displayed.getArgs()[0]);
        assertEquals(shot.range(), args[args.length - 1]);
    }

    private WeaponFire.Health hurt(Lane lane, UUID id, float amount) {
        if (conditions != Conditions.EXAMPLE) {
            // No weapon-item enchantments, so CombatRules only needs the victim's armor and toughness.
            amount = CombatRules.getDamageAfterAbsorb(null, amount, UNENCHANTED, 2, 0);
        }
        float remaining = Math.max(0, health.get(id) - amount);
        health.put(id, remaining);
        if (remaining == 0) {
            assertTrue(siege.enemyDied(id, team));
            if (kills++ == 0) firstDeath = tick;
            groups.get(lane).remove(id);
            exposed.remove(id);
            assertEquals(wave.count() - kills, home.getLast().view().remaining());
        }
        return new WeaponFire.Health(Component.literal(id.toString()), remaining);
    }
}
