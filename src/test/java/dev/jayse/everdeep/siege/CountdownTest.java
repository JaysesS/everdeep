package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class CountdownTest {
    private final UUID builder = new UUID(0, 1);
    private final UUID miner = new UUID(0, 2);
    private final UUID newcomer = new UUID(0, 3);

    @ParameterizedTest
    @CsvSource({"1,36000", "2,18000", "6,18000", "11,36000"})
    void firstModelPreparationTimes(int number, int duration) {
        var center = new Cell(-7, 69, 8);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(center, 1000, Wave.announce(number, 2, center, ZOMBIES)));
        assertEquals(duration, siege.view().orElseThrow().ticksLeft());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 6, 11})
    void oneAnnouncedAttackAfterTheLastActiveTick(int number) {
        var center = new Cell(-7, 69, 8);
        var wave = Wave.announce(number, 2, center, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(center, 1000, wave));
        var initial = siege.view().orElseThrow();
        int duration = initial.ticksLeft();
        var home = player(builder, Siege.Dimension.OVERWORLD);
        var away = player(miner, Siege.Dimension.MINING);
        var late = player(newcomer, Siege.Dimension.END);
        var first = List.of(home, away);
        first.forEach(siege::onJoin);
        for (var member : first) assertEquals(initial, received.get(member.id()).getFirst().view());

        assertFalse(siege.advance(20, first));
        var team = List.of(home, away, late);
        siege.onJoin(late);
        for (var member : team) {
            var status = received.get(member.id()).getLast().view();
            assertEquals(duration - 20, status.ticksLeft());
            assertEquals(wave, status.wave());
        }
        assertFalse(siege.advance(duration - 21, team));

        var remaining = siege.view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, remaining.stage());
        assertEquals(1, remaining.ticksLeft());
        assertEquals(number, remaining.wave().number());
        assertEquals(2, remaining.wave().participants());
        assertEquals(wave, remaining.wave());
        assertFalse(wave.groups().isEmpty());

        var restored = new Siege(ZOMBIES, remaining);
        assertTrue(restored.advance(1, team));
        var attack = restored.view().orElseThrow();
        assertEquals(Siege.Stage.BATTLE, attack.stage());
        assertEquals(wave, attack.wave());
        assertEquals(Set.of(builder, miner, newcomer), attack.defenders());
        assertEquals(0, attack.ticksLeft());
        for (var member : team) {
            var notice = received.get(member.id()).getLast();
            assertTrue(notice.announcement());
            assertEquals(attack, notice.view());
        }
        assertFalse(restored.advance(duration, team));
        assertFalse(new Siege(ZOMBIES, attack).advance(1, team));
    }

    private final Map<UUID, List<Participant.Notice>> received = new HashMap<>();

    private Participant player(UUID id, Siege.Dimension world) {
        return new Participant(id, world, true, false,
                notice -> received.computeIfAbsent(id, key -> new ArrayList<>()).add(notice));
    }

    private Siege placeWithTwoPlayers() {
        var siege = new Siege(ZOMBIES);
        var home = player(builder, Siege.Dimension.OVERWORLD);
        var away = player(miner, Siege.Dimension.MINING);
        var first = List.of(home, away);
        var center = new Cell(-7, 69, 8);
        var target = new Siege.Target(center, new Cell(-7, 68, 8));
        var plot = new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        };
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, home.dimension(), true, target, plot, first));
        return siege;
    }

    @Test
    void firstModelAnnouncesTwelveZombiesWhenEveryDrawSelectsZombie() {
        placeWithTwoPlayers();
        var group = new Wave.Group(Wave.Enemy.ZOMBIE, 12, Wave.From.NORTH);
        assertEquals(List.of(group), received.get(builder).getFirst().view().wave().groups());
        assertEquals(List.of(group), received.get(miner).getFirst().view().wave().groups());
    }

    @Test
    void firstModelDefenceRadiusCoversChunksAroundNegativeCoordinates() {
        var siege = placeWithTwoPlayers();
        var team = List.of(player(builder, Siege.Dimension.OVERWORLD), player(miner, Siege.Dimension.MINING));
        assertEquals(new Siege.DefenceArea(-5, 3, -4, 4), siege.activeArea(team).orElseThrow());
    }

    @Test
    void announcementAndCountdownFollowAllPlayersBetweenWorlds() {
        var siege = placeWithTwoPlayers();
        var announcement = received.get(builder).getFirst();
        assertTrue(announcement.announcement());
        assertEquals(List.of(announcement), received.get(miner));
        assertEquals(2, announcement.view().wave().participants());
        assertEquals(1, announcement.view().wave().number());
        int duration = announcement.view().ticksLeft();
        var groups = announcement.view().wave().groups();
        var first = List.of(player(builder, Siege.Dimension.OVERWORLD), player(miner, Siege.Dimension.MINING));
        assertFalse(siege.advance(20, first));
        var late = player(newcomer, Siege.Dimension.NETHER);
        siege.onJoin(late);
        var countdown = received.get(builder).getLast();
        assertEquals(duration - 20, countdown.view().ticksLeft());
        assertEquals(countdown, received.get(miner).getLast());
        assertEquals(countdown.view(), received.get(newcomer).getFirst().view());
        assertEquals(announcement.view().wave(), countdown.view().wave());

        var distant = List.of(player(builder, Siege.Dimension.END), player(miner, Siege.Dimension.END),
                player(newcomer, Siege.Dimension.END));
        var area = siege.activeArea(distant).orElseThrow();
        assertEquals(siege.activeArea(first).orElseThrow(), area);
        assertTrue(siege.advance(duration - 20, distant));
        assertEquals(area, siege.activeArea(distant).orElseThrow());
        for (var participant : distant) {
            var battle = received.get(participant.id()).getLast();
            assertEquals(Siege.Stage.BATTLE, battle.view().stage());
            assertEquals(announcement.view().wave(), battle.view().wave());
            assertEquals(0, battle.view().ticksLeft());
        }
        var deployed = new ArrayList<Wave.Group>();
        java.util.function.Function<Wave.Group, UUID> spawn = group -> {
            deployed.add(group);
            return new UUID(1, deployed.size());
        };
        siege.deploy(spawn);
        siege.deploy(spawn);
        var announced = groups.stream().flatMap(group -> Collections.nCopies(group.count(), group).stream()).toList();
        assertEquals(announced, deployed);
    }

    @Test
    void theServerReleasesOnlyTheAnnouncedGroupsAndRetriesOnlyMissingMobs() {
        var north = new Wave.Group(Wave.Enemy.ZOMBIE, 2, Wave.From.NORTH);
        var south = new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.SOUTH);
        var wave = new Wave(1, 2, List.of(north, south));
        var siege = new Siege(ZOMBIES, Siege.View.preparation(new Cell(1, 65, 2), 1000, wave));
        var spawned = new ArrayList<Wave.Group>();
        java.util.function.Function<Wave.Group, UUID> spawn = group -> {
            spawned.add(group);
            return new UUID(1, spawned.size());
        };
        assertEquals(3, wave.count());
        siege.deploy(spawn);
        assertTrue(spawned.isEmpty());

        siege.advance(wave.preparationTicks(), List.of(player(builder, Siege.Dimension.OVERWORLD), player(miner, Siege.Dimension.MINING)));
        siege.deploy(group -> spawned.size() < 2 ? spawn.apply(group) : null);
        assertEquals(List.of(north, north), spawned);
        siege = new Siege(ZOMBIES, siege.view().orElseThrow());
        siege.deploy(spawn);
        siege.deploy(spawn);
        assertEquals(List.of(north, north, south), spawned);
    }
}
