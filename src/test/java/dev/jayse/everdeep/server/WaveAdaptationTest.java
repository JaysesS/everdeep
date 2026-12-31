package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntUnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Wave.Enemy.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class WaveAdaptationTest {
    private final Cell core = new Cell(-4, 70, 0);
    private final Map<Cell, Wave.Lava> surface = new HashMap<>();
    private final List<Wave> home = new ArrayList<>();
    private final List<Wave> away = new ArrayList<>();
    private final List<Participant> team = List.of(
            player(1, Siege.Dimension.OVERWORLD, home), player(2, Siege.Dimension.END, away));

    private Participant player(int id, Siege.Dimension world, List<Wave> announcements) {
        return new Participant(new UUID(5, id), world, true, false, notice -> {
            if (notice.announcement()) announcements.add(notice.view().wave());
        });
    }

    private Wave.Planner planner(IntUnaryOperator draw) {
        return new Wave.Planner(draw, column -> column, (x, z) -> true, surface::get, n -> n - 1);
    }

    private SiegeData place(IntUnaryOperator draw) {
        var data = new SiegeData(planner(draw));
        var target = new Siege.Target(core, new Cell(core.x(), core.y() - 1, core.z()));
        assertEquals(Siege.Placement.PLACED, data.siege().placeCore(target, Siege.Dimension.OVERWORLD, true, target,
                new Siege.Site() {
                    public boolean freeAndSupported(Cell part) { return true; }
                    public boolean install(List<Cell> parts) { return true; }
                }, team));
        assertEquals(home, away);
        return data;
    }

    private void lava(int x, int y, int z) {
        var column = new Cell(core.x() + x, core.y(), core.z() + z);
        surface.put(column, new Wave.Lava(y, true));
    }

    private void moat() {
        for (int x = -1; x <= 1; x++) lava(x, 68, -14);
    }

    @ParameterizedTest
    @CsvSource({"false,4", "true,5"})
    void firstModelGivesTheExtraDrawOnlyToFireResistantZombies(boolean trench, int weight) {
        if (trench) moat();
        var index = new AtomicInteger();
        place(bound -> {
            assertEquals(weight, bound);
            return index.getAndIncrement() % bound;
        });
        var wave = home.getFirst();
        assertEquals(12, wave.count());
        assertEquals(List.of(new Wave.Group(ZOMBIE, 3, Wave.From.NORTH),
                new Wave.Group(SKELETON, 3, Wave.From.NORTH),
                new Wave.Group(SPIDER, trench ? 2 : 3, Wave.From.NORTH),
                new Wave.Group(FIRE_ZOMBIE, trench ? 4 : 3, Wave.From.NORTH)), wave.groups());
    }

    @ParameterizedTest
    @ValueSource(strings = {"single", "spill", "parallel", "gap", "steps", "south", "behind"})
    void lavaThatDoesNotCrossTheApproachKeepsTheDryWeights(String shape) {
        var dry = new ArrayList<Integer>();
        var expected = Wave.announce(1, 2, core, planner(n -> { dry.add(n); return 0; }));
        switch (shape) {
            case "single" -> lava(0, 68, -14);
            case "spill" -> {
                for (int x = -3; x <= 3; x++) {
                    surface.put(new Cell(core.x() + x, core.y(), -14), new Wave.Lava(68, x == 0));
                }
            }
            case "parallel" -> { for (int z = -16; z < -10; z++) lava(0, 68, z); }
            case "gap" -> { lava(-1, 68, -14); lava(1, 68, -14); }
            case "steps" -> { moat(); lava(1, 67, -14); }
            case "south" -> { for (int x = -1; x <= 1; x++) lava(x, 68, 14); }
            case "behind" -> { for (int x = -1; x <= 1; x++) lava(x, 68, -60); }
            default -> fail();
        }
        var bounds = new ArrayList<Integer>();
        place(n -> { bounds.add(n); return 0; });
        assertEquals(dry, bounds);
        assertEquals(expected, home.getFirst());
    }

    private int dryWeight() {
        var dryWeight = new AtomicInteger();
        Wave.announce(1, 2, core, planner(n -> { dryWeight.set(n); return 0; }));
        return dryWeight.get();
    }

    @Test
    void aWiderContinuousMoatCountsWhenTheTwoSourcesAreOutsideTheCentralThreeBlocks() {
        int dry = dryWeight();
        for (int x = -3; x <= 3; x++) {
            surface.put(new Cell(core.x() + x, core.y(), -14), new Wave.Lava(68, Math.abs(x) == 3));
        }
        place(n -> n > dry ? n - 1 : 0);
        assertEquals(FIRE_ZOMBIE, home.getFirst().groups().getFirst().enemy());
    }

    @Test
    void aLateMoatAffectsTheNextAnnouncementOnlyAndNeverForcesTheVariant() {
        int dry = dryWeight();
        IntUnaryOperator onlyExtraSlot = bound -> bound > dry ? bound - 1 : 0;
        var data = place(onlyExtraSlot);
        var first = home.getFirst();
        assertEquals(ZOMBIE, first.groups().getFirst().enemy());
        moat();
        var siege = SiegeData.load(data.save(new CompoundTag(), null), planner(onlyExtraSlot)).siege();
        assertTrue(siege.advance(first.preparationTicks(), team));
        var emitted = new ArrayList<Wave.Group>();
        assertTrue(siege.deploy(group -> {
            emitted.add(group);
            return new UUID(6, emitted.size());
        }));
        assertEquals(first.groups().stream().flatMap(g -> Collections.nCopies(g.count(), g).stream()).toList(), emitted);
        for (var id : siege.view().orElseThrow().enemies()) assertTrue(siege.enemyDied(id, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        for (var member : team) assertTrue(siege.vote(1, member.id(), WaveRewards.Bonus.CORE, team, n -> fail()));
        var second = home.getLast();
        assertEquals(2, second.number());
        assertTrue(second.groups().stream().allMatch(g -> g.enemy() == FIRE_ZOMBIE));
        assertEquals(home, away);
        assertEquals(List.of(new Wave.Group(ZOMBIE, first.count(), Wave.From.NORTH)),
                Wave.announce(1, 2, core, planner(n -> 0)).groups());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5})
    void theFireResistantVariantKeepsItsNameAndRankThroughReloadAndDeployment(int number) {
        int dry = dryWeight();
        moat();
        var wave = Wave.announce(number, 2, core, planner(n -> {
            assertTrue(n > dry);
            return n - 1;
        }));
        var original = new SiegeData(new Siege(planner(n -> fail()), Siege.View.preparation(core, 1000, wave)));
        surface.clear();
        var loaded = SiegeData.load(original.save(new CompoundTag(), null), planner(n -> fail("no redraw")));
        team.forEach(loaded::onJoin);
        assertEquals(List.of(wave), home);
        assertEquals(home, away);
        var siege = loaded.siege();
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var emitted = new ArrayList<Wave.Group>();
        assertTrue(siege.deploy(group -> {
            emitted.add(group);
            return new UUID(6, emitted.size());
        }));
        assertEquals(wave.groups().stream().flatMap(g -> Collections.nCopies(g.count(), g).stream()).toList(), emitted);
        var variant = Component.translatable("everdeep.siege.fire_zombie");
        for (var group : wave.groups()) {
            assertEquals(FIRE_ZOMBIE, group.enemy());
            var name = group.rank() == Wave.Rank.MINI_BOSS ? Component.translatable("everdeep.siege.mini_boss", variant) : variant;
            assertEquals(Component.translatable("everdeep.siege.group",
                    Component.translatable("everdeep.direction.north"), name, group.count()), SiegeMessages.group(group));
            assertEquals(Component.translatable("everdeep.siege.enemy", name, number), SiegeMessages.enemy(group, number));
        }
    }

    @Test
    void onlyFireZombiesReceiveAnUnlimitedFireResistanceEffect() {
        for (var enemy : List.of(ZOMBIE, SKELETON, SPIDER, BREACH_GOLEM)) {
            var group = new Wave.Group(enemy, 1, Wave.From.NORTH, enemy == BREACH_GOLEM ? Wave.Rank.BOSS : Wave.Rank.REGULAR);
            assertTrue(WaveAttack.prepare(group, mock(AttributeInstance.class), health -> fail(),
                    (effect, duration) -> fail()));
        }
        moat();
        for (int number : new int[]{1, 5}) {
            var group = Wave.announce(number, 2, core, planner(n -> n - 1)).groups().getFirst();
            assertEquals(FIRE_ZOMBIE, group.enemy());
            var effects = new ArrayList<String>();
            assertTrue(WaveAttack.prepare(group, mock(AttributeInstance.class), health -> {}, (key, duration) -> {
                assertEquals(-1, duration);
                return effects.add(key.location().toString());
            }));
            assertEquals(List.of("minecraft:fire_resistance"), effects);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5})
    void refusalOfTheEffectLeavesTheEnemyInReserveForTheNextAttempt(int number) {
        moat();
        var wave = Wave.announce(number, 2, core, planner(n -> n - 1));
        var data = new SiegeData(new Siege(planner(n -> fail()), Siege.View.preparation(core, 1000, wave)));
        var siege = data.siege();
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var id = new UUID(6, 1);
        var maximum = mock(AttributeInstance.class);
        assertFalse(siege.deploy(group -> WaveAttack.prepare(group, maximum,
                health -> fail(), (key, duration) -> false) ? id : null));
        assertEquals(0, siege.view().orElseThrow().deployed());
        assertEquals(wave.count(), siege.view().orElseThrow().remaining());
        var retry = SiegeData.load(data.save(new CompoundTag(), null), planner(n -> fail())).siege();
        var spawned = new ArrayList<Wave.Group>();
        assertTrue(retry.deploy(group -> {
            if (!spawned.isEmpty()) return null;
            assertEquals(FIRE_ZOMBIE, group.enemy());
            if (!WaveAttack.prepare(group, maximum, value -> {}, (key, duration) -> true)) return null;
            spawned.add(group);
            return id;
        }));
        assertEquals(List.of(wave.groups().getFirst()), spawned);
        assertEquals(1, retry.view().orElseThrow().deployed());
    }

    @Test
    void formatSevenDistinguishesTheNewEnemyWhileReadingOldAnnouncementsUnchanged() {
        var prior = place(n -> 0);
        var old = prior.save(new CompoundTag(), null);
        old.putInt("format", 6);
        moat();
        var data = SiegeData.load(old, planner(n -> fail("no redraw during migration")));
        assertEquals(home.getFirst(), data.siege().view().orElseThrow().wave());
        var latest = place(n -> n - 1).save(new CompoundTag(), null);
        assertEquals(SiegeData.FORMAT, latest.getInt("format"));
        latest.putInt("format", 7);
        assertEquals(FIRE_ZOMBIE, SiegeData.load(latest, planner(n -> fail()))
                .siege().view().orElseThrow().wave().groups().getFirst().enemy());
    }
}
