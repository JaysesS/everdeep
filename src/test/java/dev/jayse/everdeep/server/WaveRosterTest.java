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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class WaveRosterTest {
    private static final Cell center = new Cell(0, 64, 0);
    private final Map<UUID, List<Wave>> announced = new HashMap<>();

    private Participant player(int id, Siege.Dimension world, boolean spectator) {
        var player = new UUID(5, id);
        var inbox = new ArrayList<Wave>();
        announced.put(player, inbox);
        return new Participant(player, world, true, spectator, n -> inbox.add(n.view().wave()));
    }

    private void place(Siege siege, List<Participant> present) {
        var target = new Siege.Target(center, new Cell(0, 63, 0));
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target,
                new Siege.Site() {
                    public boolean freeAndSupported(Cell part) { return true; }
                    public boolean install(List<Cell> parts) { return true; }
                }, present));
    }

    @ParameterizedTest
    @CsvSource({"1,8", "2,12"})
    void firstModelDrawsOncePerPointAndKeepsTheRosterAcrossLoginAndReload(int participants, int points) {
        var draws = new AtomicInteger();
        var data = new SiegeData(bound -> {
            assertEquals(3, bound);
            return draws.getAndIncrement() % bound;
        });
        var present = new ArrayList<Participant>();
        present.add(player(1, Siege.Dimension.OVERWORLD, false));
        if (participants == 2) present.add(player(2, Siege.Dimension.MINING, false));
        present.add(player(3, Siege.Dimension.END, true));
        place(data.siege(), present);
        var first = announced.get(present.getFirst().id()).getFirst();
        for (var member : present) assertEquals(List.of(first), announced.get(member.id()));
        assertEquals(participants, first.participants());
        assertEquals(points, first.count());
        assertEquals(points, draws.get());
        assertEquals(List.of(new Wave.Group(Wave.Enemy.ZOMBIE, (points + 2) / 3, Wave.From.NORTH),
                new Wave.Group(Wave.Enemy.SKELETON, (points + 1) / 3, Wave.From.NORTH),
                new Wave.Group(Wave.Enemy.SPIDER, points / 3, Wave.From.NORTH)), first.groups());
        var late = player(4, Siege.Dimension.NETHER, false);
        present.add(late);
        data.onJoin(late);
        var saved = data.save(new CompoundTag(), null);
        var loaded = SiegeData.load(saved, null, n -> fail("the wave was already announced"));
        for (var member : present) loaded.onJoin(member);
        var siege = loaded.siege();
        assertTrue(siege.advance(first.preparationTicks(), present));
        assertTrue(siege.view().orElseThrow().livingDefender(late.id()));
        for (var member : present) assertEquals(Collections.nCopies(3, first), announced.get(member.id()));
        var spawned = new ArrayList<Wave.Group>();
        assertTrue(siege.deploy(group -> {
            spawned.add(group);
            return new UUID(6, spawned.size());
        }));
        assertEquals(first.groups().stream().flatMap(g -> Collections.nCopies(g.count(), g).stream()).toList(), spawned);
        assertFalse(siege.enemyDied(new UUID(7, 1), present));
        assertEquals(points, siege.view().orElseThrow().remaining());
    }

    @ParameterizedTest
    @CsvSource({"ZOMBIE,zombie", "SKELETON,skeleton", "SPIDER,spider"})
    void waveEnemiesUseTheAnnouncedNameAndShowTheirWave(Wave.Enemy enemy, String type) {
        var name = Component.translatable("entity.minecraft." + type);
        var group = new Wave.Group(enemy, 3, Wave.From.NORTH);
        assertEquals(Component.translatable("everdeep.siege.group",
                Component.translatable("everdeep.direction.north"), name, 3), SiegeMessages.group(group));
        assertEquals(Component.translatable("everdeep.siege.enemy", name, 48), SiegeMessages.enemy(enemy, 48));
    }

    @Test
    void laterRegularWaveCanBeAllSpidersAndOnlyCountsRealEnemies() {
        var wave = Wave.announce(48, 1, center, bound -> 2);
        assertEquals(List.of(new Wave.Group(Wave.Enemy.SPIDER, 102, Wave.From.NORTH)), wave.groups());
        var siege = new Siege(Siege.View.preparation(center, 1000, wave));
        var team = List.of(player(1, Siege.Dimension.OVERWORLD, false));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertFalse(siege.deploy(group -> null));
        assertEquals(wave.count(), siege.view().orElseThrow().remaining());
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        var spiders = new ArrayList<UUID>();
        while (spiders.size() < wave.count()) {
            assertTrue(siege.deploy(group -> {
                assertEquals(Wave.Enemy.SPIDER, group.enemy());
                spiders.add(new UUID(8, spiders.size()));
                return spiders.getLast();
            }));
            for (var id : siege.view().orElseThrow().enemies()) {
                assertTrue(siege.enemyDied(id, team));
                assertFalse(siege.enemyDied(id, team));
            }
        }
        assertEquals(102, spiders.size());
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
    }

    @Test
    void theNextPreparationUsesANewDrawAndTheNewTeamEvenAfterLoading() {
        var data = new SiegeData(bound -> 0);
        var one = player(1, Siege.Dimension.OVERWORLD, false);
        place(data.siege(), List.of(one));
        var first = announced.get(one.id()).getFirst();
        assertTrue(data.siege().advance(first.preparationTicks(), List.of(one)));
        var online = List.of(one, player(2, Siege.Dimension.END, false));
        var ids = new ArrayList<UUID>();
        assertTrue(data.siege().deploy(group -> {
            ids.add(new UUID(2, ids.size()));
            return ids.getLast();
        }));
        for (var id : ids) assertTrue(data.siege().enemyDied(id, online));
        assertEquals(Siege.Outcome.VICTORY, data.siege().finishBattle(online));
        var loaded = SiegeData.load(data.save(new CompoundTag(), null), null, bound -> 1);
        assertTrue(loaded.siege().vote(1, one.id(), WaveRewards.Bonus.CORE, online, n -> fail("unanimous")));
        var next = announced.get(one.id()).getLast();
        assertEquals(next, announced.get(online.getLast().id()).getLast());
        assertEquals(2, next.number());
        assertEquals(2, next.participants());
        assertEquals(List.of(new Wave.Group(Wave.Enemy.SKELETON, 15, Wave.From.NORTH)), next.groups());
    }
}
