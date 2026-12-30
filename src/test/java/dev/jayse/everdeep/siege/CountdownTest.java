package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class CountdownTest {
    private final UUID builder = new UUID(0, 1);
    private final UUID miner = new UUID(0, 2);
    private final UUID newcomer = new UUID(0, 3);

    @ParameterizedTest
    @CsvSource({"1,36000", "2,18000", "6,18000", "11,36000"})
    void oneAnnouncedAttackAfterTheLastActiveTick(int number, int duration) {
        var center = new Cell(-7, 69, 8);
        var wave = Wave.announce(number, 2, center);
        var siege = new Siege(Siege.View.preparation(center, 1000, wave));
        assertEquals(duration, siege.view().orElseThrow().ticksLeft());
        assertFalse(siege.advance(1, Set.of(builder, miner)));
        var team = Set.of(builder, miner, newcomer);
        assertFalse(siege.advance(duration - 2, team));

        var remaining = siege.view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, remaining.stage());
        assertEquals(1, remaining.ticksLeft());
        assertEquals(number, remaining.wave().number());
        assertEquals(2, remaining.wave().participants());
        assertEquals(wave, remaining.wave());
        assertFalse(wave.groups().isEmpty());

        var restored = new Siege(remaining);
        assertTrue(restored.advance(1, team));
        var attack = restored.view().orElseThrow();
        assertEquals(Siege.Stage.BATTLE, attack.stage());
        assertEquals(wave, attack.wave());
        assertEquals(team, attack.defenders());
        assertEquals(0, attack.ticksLeft());
        assertFalse(restored.advance(duration, team));
        assertFalse(new Siege(attack).advance(1, team));
    }

    @Test
    void movingBothDefendersToTheEndDoesNotReleaseTheOverworldApproaches() {
        var center = new Cell(-7, 69, 8);
        var preparation = Siege.View.preparation(center, 1000, Wave.announce(1, 2, center));
        var siege = new Siege(preparation);
        var initial = Map.of(builder, Siege.Dimension.OVERWORLD, miner, Siege.Dimension.MINING);
        assertFalse(siege.advance(1, initial.keySet()));
        var distant = Map.of(builder, Siege.Dimension.END, miner, Siege.Dimension.END);
        assertTrue(siege.advance(35_999, distant.keySet()));
        var area = siege.view().orElseThrow().defenceArea();
        assertEquals(-5, area.minChunkX());
        assertEquals(3, area.maxChunkX());
        assertEquals(-4, area.minChunkZ());
        assertEquals(4, area.maxChunkZ());
        assertEquals(preparation.defenceArea(), area);
    }

    @Test
    void theServerReleasesOnlyTheAnnouncedGroupsAndRetriesOnlyMissingMobs() {
        var north = new Wave.Group(Wave.Enemy.ZOMBIE, 2, Wave.From.NORTH);
        var south = new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.SOUTH);
        var wave = new Wave(1, 2, List.of(north, south));
        var siege = new Siege(Siege.View.preparation(new Cell(1, 65, 2), 1000, wave));
        var spawned = new ArrayList<Wave.Group>();
        assertEquals(3, wave.count());
        siege.deploy(spawned::add);
        assertTrue(spawned.isEmpty());

        siege.advance(36_000, Set.of(builder, miner));
        siege.deploy(group -> spawned.size() < 2 && spawned.add(group));
        assertEquals(List.of(north, north), spawned);
        siege = new Siege(siege.view().orElseThrow());
        siege.deploy(spawned::add);
        siege.deploy(spawned::add);
        assertEquals(List.of(north, north, south), spawned);
    }
}
