package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.BaseAssets;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntUnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.onFlatGround;
import static org.junit.jupiter.api.Assertions.*;

class WaveRosterTest {
    private static final Cell center = new Cell(0, 64, 0);
    private final Map<UUID, List<Wave>> announced = new HashMap<>();

    private Participant player(int id, Siege.Dimension world, boolean spectator) {
        var player = new UUID(5, id);
        var inbox = new ArrayList<Wave>();
        announced.put(player, inbox);
        return new Participant(player, world, true, spectator, notice -> {
            if (notice.announcement()) inbox.add(notice.view().wave());
        });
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
    @CsvSource({"1,1,8", "1,2,12", "2,2,15", "48,1,102", "48,2,153"})
    void firstModelSpendsOnePointPerRegularWithEqualWeights(int number, int participants, int points) {
        var draws = new AtomicInteger();
        var present = team(number, participants);
        announce(number, present, bound -> {
            assertEquals(4, bound);
            return draws.getAndIncrement() % bound;
        });
        var wave = announced.get(present.getFirst().id()).getFirst();
        assertEquals(number, wave.number());
        assertEquals(participants, wave.participants());
        assertEquals(points, wave.count());
        assertEquals(points, draws.get());
        var expected = new ArrayList<Wave.Group>();
        int zombies = (points + 3) / 4;
        if (number == 48) {
            expected.add(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH, Wave.Rank.REGULAR, true));
            zombies--;
        }
        expected.add(new Wave.Group(Wave.Enemy.ZOMBIE, zombies, Wave.From.NORTH));
        expected.add(new Wave.Group(Wave.Enemy.SKELETON, (points + 2) / 4, Wave.From.NORTH));
        expected.add(new Wave.Group(Wave.Enemy.SPIDER, (points + 1) / 4, Wave.From.NORTH));
        expected.add(new Wave.Group(Wave.Enemy.FIRE_ZOMBIE, points / 4, Wave.From.NORTH));
        assertEquals(expected, wave.groups());
    }

    private SiegeData announce(int number, List<Participant> present, IntUnaryOperator draw) {
        if (number == 1) {
            var data = new SiegeData(onFlatGround(draw));
            place(data.siege(), present);
            return data;
        }
        var previous = Wave.announce(number - 1, 1, center, ZOMBIES);
        var voter = present.getFirst().id();
        var reward = new Siege.View(center, 1000, previous, 20, Siege.Stage.REWARD, Set.of(voter),
                Set.of(), previous.count(), Map.of(), WaveRewards.NONE, BaseAssets.EMPTY);
        var data = new SiegeData(new Siege(onFlatGround(draw), reward, number));
        assertTrue(data.siege().vote(number - 1, voter, WaveRewards.Bonus.CORE, present, n -> fail()));
        return data;
    }

    private ArrayList<Participant> team(int number, int participants) {
        var present = new ArrayList<Participant>();
        present.add(player(1, Siege.Dimension.OVERWORLD, false));
        // The mine is available at core placement and closes for the vote.
        if (participants == 2) present.add(player(2, number == 1 ? Siege.Dimension.MINING : Siege.Dimension.END, false));
        present.add(player(3, Siege.Dimension.END, true));
        return present;
    }

    @ParameterizedTest
    @CsvSource({"1,1", "1,2", "48,1", "48,2"})
    void everyoneReceivesTheSameAttackAfterLateEntryAndReload(int number, int participants) {
        var present = team(number, participants);
        var draws = new AtomicInteger();
        var data = announce(number, present, bound -> number == 48 ? 2 : draws.getAndIncrement() % bound);
        var wave = announced.get(present.getFirst().id()).getFirst();
        assertEquals(number, wave.number());
        assertEquals(participants, wave.participants());
        for (var member : present) assertEquals(List.of(wave), announced.get(member.id()));
        if (number == 48) {
            assertEquals(1, wave.groups().size());
            assertEquals(Wave.Enemy.SPIDER, wave.groups().getFirst().enemy());
        }
        var late = player(4, number == 1 ? Siege.Dimension.NETHER : Siege.Dimension.MINING, false);
        present.add(late);
        data.onJoin(late);
        var loaded = SiegeData.load(data.save(new CompoundTag(), null), onFlatGround(n -> fail("no redraw")));
        for (var member : present) loaded.onJoin(member);
        var siege = loaded.siege();
        assertTrue(siege.advance(wave.preparationTicks(), present));
        assertTrue(siege.view().orElseThrow().livingDefender(late.id()));
        for (var member : present) assertEquals(Collections.nCopies(3, wave), announced.get(member.id()));
        assertFalse(siege.deploy(group -> null));
        assertFalse(siege.enemyDied(new UUID(7, 1), present));
        assertEquals(wave.count(), siege.view().orElseThrow().remaining());
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(present));
        var spawned = new ArrayList<Wave.Group>();
        while (spawned.size() < wave.count()) {
            assertTrue(siege.deploy(group -> {
                spawned.add(group);
                return new UUID(6, spawned.size());
            }));
            for (var id : siege.view().orElseThrow().enemies()) {
                assertTrue(siege.enemyDied(id, present));
                assertFalse(siege.enemyDied(id, present));
            }
        }
        var expected = wave.groups().stream().flatMap(g -> Collections.nCopies(g.count(), g).stream()).toList();
        assertEquals(expected, spawned);
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(present));
    }

    @ParameterizedTest
    @CsvSource({"ZOMBIE,zombie", "SKELETON,skeleton", "SPIDER,spider"})
    void waveEnemiesUseTheAnnouncedNameAndShowTheirWave(Wave.Enemy enemy, String type) {
        var name = Component.translatable("entity.minecraft." + type);
        var group = new Wave.Group(enemy, 3, Wave.From.NORTH);
        assertEquals(Component.translatable("everdeep.siege.group",
                Component.translatable("everdeep.direction.north"), name, 3), SiegeMessages.group(group));
        assertEquals(Component.translatable("everdeep.siege.enemy", name, 48), SiegeMessages.enemy(group, 48));
    }

    @Test
    void formatOneKeepsItsOriginalZombiesWithoutUsingTheNextWaveDraw() {
        var saved = new CompoundTag();
        saved.putInt("format", 1);
        saved.putLong("center", SiegeData.pos(center).asLong());
        saved.putInt("wave", 1);
        saved.putInt("ticks", 10);
        saved.putDouble("health", 1000);
        var loaded = SiegeData.load(saved, onFlatGround(n -> fail("no redraw during migration")));
        var wave = loaded.siege().view().orElseThrow().wave();
        assertEquals(List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 8, Wave.From.NORTH)), wave.groups());
    }

    @Test
    void theNextPreparationUsesANewDrawAndTheNewTeamEvenAfterLoading() {
        var data = new SiegeData(ZOMBIES);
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
        var loaded = SiegeData.load(data.save(new CompoundTag(), null), onFlatGround(bound -> 1));
        assertTrue(loaded.siege().vote(1, one.id(), WaveRewards.Bonus.CORE, online, n -> fail("unanimous")));
        var next = announced.get(one.id()).getLast();
        assertEquals(next, announced.get(online.getLast().id()).getLast());
        assertEquals(2, next.number());
        assertEquals(2, next.participants());
        assertEquals(1, next.groups().size());
        assertEquals(Wave.Enemy.SKELETON, next.groups().getFirst().enemy());
    }
}
