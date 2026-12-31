package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.onFlatGround;
import static org.junit.jupiter.api.Assertions.*;

class BuilderWaveTest {
    @Test
    void aRestartDoesNotAppointAnotherBuilderAfterTheFirstOneDies() {
        var core = new Cell(0, 70, 0);
        var planner = onFlatGround(bound -> 0);
        var wave = Wave.announce(6, 1, core, planner);
        var siege = new Siege(planner, Siege.View.preparation(core, 1000, wave));
        var team = List.of(new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {}));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var id = new UUID(2, 1);
        assertFalse(siege.deploy(group -> null));
        assertTrue(siege.builder().isEmpty());
        assertTrue(siege.deploy(group -> group.builder() ? id : null));
        assertEquals(id, siege.builder().orElseThrow().enemy());
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        var loaded = SiegeData.load(saved, planner).siege();
        assertEquals(siege.builder(), loaded.builder());
        assertTrue(loaded.enemyDied(id, team));
        var resumed = SiegeData.load(new SiegeData(loaded).save(new CompoundTag(), null), planner).siege();
        assertTrue(resumed.deploy(group -> {
            assertFalse(group.builder());
            return new UUID(2, resumed.view().orElseThrow().deployed() + 1);
        }));
        assertTrue(resumed.builder().isEmpty());
    }

    private Wave.Planner moat(int draw) {
        return new Wave.Planner(bound -> draw, column -> column, (x, z) -> true,
                part -> Math.abs(part.x()) <= 1 && part.z() == -14 ? new Wave.Lava(69, true) : null,
                bound -> bound - 1);
    }

    @ParameterizedTest
    @CsvSource({"5,24", "6,27", "10,39", "15,54"})
    void firstModelKeepsTheBudgetForTwoPlayers(int number, int points) {
        for (int draw = 0; draw < 5; draw++) {
            var wave = Wave.announce(number, 2, new Cell(0, 70, 0), moat(draw));
            assertEquals(points, wave.groups().stream().mapToInt(g -> g.count() * g.rank().cost()).sum());
        }
    }

    @ParameterizedTest
    @CsvSource({"5,0,0", "5,1,0", "5,2,0", "5,3,0", "5,4,0", "6,0,1", "6,1,0", "6,2,0", "6,3,1",
            "6,4,1", "10,0,1", "15,0,1"})
    void theAnnouncedBuilderIsOnePaidRegularAndKeepsTheRoleOnReload(int number, int draw, int count) {
        var core = new Cell(0, 70, 0);
        var planner = moat(draw);
        var wave = Wave.announce(number, 2, core, planner);
        var siege = new Siege(planner, Siege.View.preparation(core, 1000, wave));
        var home = new ArrayList<Participant.Notice>();
        var away = new ArrayList<Participant.Notice>();
        var team = List.of(new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, home::add),
                new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, away::add));
        team.forEach(siege::onJoin);
        assertEquals(wave, home.getLast().view().wave());
        assertEquals(home.getLast(), away.getLast());
        var builders = wave.groups().stream().filter(Wave.Group::builder).toList();
        assertEquals(count, builders.size());
        for (var group : builders) {
            assertEquals(1, group.count());
            assertEquals(Wave.Rank.REGULAR, group.rank());
            var name = Component.translatable("everdeep.siege.builder",
                    Component.translatable(draw >= 3 ? "everdeep.siege.fire_zombie" : "entity.minecraft.zombie"));
            assertEquals(Component.translatable("everdeep.siege.group", Component.translatable("everdeep.direction.north"),
                    name, 1), SiegeMessages.group(group));
            assertEquals(Component.translatable("everdeep.siege.enemy", name, number), SiegeMessages.enemy(group, number));
        }
        var loaded = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null),
                onFlatGround(bound -> fail("no redraw"))).siege();
        assertEquals(wave, loaded.view().orElseThrow().wave());
        assertTrue(loaded.advance(wave.preparationTicks(), team));
        var spawned = new ArrayList<Wave.Group>();
        assertTrue(loaded.deploy(group -> {
            spawned.add(group);
            return new UUID(2, spawned.size());
        }));
        assertEquals(wave.count(), spawned.size());
        assertEquals(builders, spawned.stream().filter(Wave.Group::builder).toList());
        assertEquals(count == 1, loaded.builder().isPresent());
    }
}
