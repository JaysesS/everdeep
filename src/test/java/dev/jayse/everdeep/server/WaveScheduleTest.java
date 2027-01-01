package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntUnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.onFlatGround;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WaveScheduleTest {
    private final Cell center = new Cell(1, 66, 0);
    private final List<Wave> home = new ArrayList<>();
    private final List<Wave> away = new ArrayList<>();
    private final List<Participant> team = List.of(
            player(1, Siege.Dimension.OVERWORLD, home), player(2, Siege.Dimension.END, away));

    private Participant player(int id, Siege.Dimension world, List<Wave> announcements) {
        return new Participant(new UUID(3, id), world, true, false, notice -> {
            if (notice.announcement()) announcements.add(notice.view().wave());
        });
    }

    private SiegeData announce(int number, IntUnaryOperator draw) {
        var previous = Wave.announce(number - 1, 2, center, ZOMBIES);
        var voter = team.getFirst().id();
        var reward = new Siege.View(center, 1000, previous, 20, Siege.Stage.REWARD, Set.of(voter),
                Set.of(), previous.count(), Map.of(), WaveRewards.NONE, BaseAssets.EMPTY);
        var data = new SiegeData(new Siege(onFlatGround(draw), reward, number));
        assertTrue(data.siege().vote(number - 1, voter, WaveRewards.Bonus.CORE, team, n -> fail()));
        return data;
    }

    @ParameterizedTest
    @CsvSource({"5,24,4,20", "10,39,8,31", "15,54,4,50", "20,69,8,61"})
    void firstModelReservesTheRequiredCostBeforeSelectingRegulars(int number, int budget, int cost, int regulars) {
        var draws = new AtomicInteger();
        announce(number, bound -> {
            assertEquals(4, bound);
            return draws.getAndIncrement() % bound;
        });
        var wave = home.getFirst();
        assertEquals(2, wave.participants());
        assertEquals(regulars + 1, wave.count());
        assertEquals(cost, wave.groups().getFirst().rank().cost());
        assertEquals(budget, wave.groups().stream().mapToInt(g -> g.rank().cost() * g.count()).sum());
        assertEquals(regulars + (number % 10 == 5 ? 1 : 0), draws.get());
        assertEquals(number % 10 == 5 ? 2 : 1, wave.groups().getFirst().healthMultiplier());
        assertEquals(home, away);
    }

    @ParameterizedTest
    @CsvSource({"0,ZOMBIE", "1,SKELETON", "2,SPIDER", "3,FIRE_ZOMBIE"})
    void firstModelSelectsTheMiniBossFirstAndDoublesItsOwnHealthOnce(int first, Wave.Enemy type) {
        var draws = new AtomicInteger();
        announce(5, bound -> draws.getAndIncrement() == 0 ? first : (first + 1) % bound);
        var groups = home.getFirst().groups();
        var leader = groups.getFirst();
        assertEquals(type, leader.enemy());
        assertNotEquals(type, groups.getLast().enemy());
        var maxHealth = mock(AttributeInstance.class);
        var currentHealth = new ArrayList<Float>();
        when(maxHealth.getValue()).thenReturn(leader.enemy() == Wave.Enemy.SPIDER ? 32.0 : 40.0);
        assertTrue(WaveAttack.prepare(leader, maxHealth, currentHealth::add, (key, duration) -> true));
        var applied = ArgumentCaptor.forClass(AttributeModifier.class);
        verify(maxHealth).addPermanentModifier(applied.capture());
        var restored = AttributeModifier.load(applied.getValue().save());
        assertNotNull(restored);
        assertEquals(AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, restored.operation());
        assertEquals(2, 1 + restored.amount());
        assertEquals(List.of((float) maxHealth.getValue()), currentHealth);
        var loadedHealth = mock(AttributeInstance.class);
        when(loadedHealth.hasModifier(restored.id())).thenReturn(true);
        assertTrue(WaveAttack.isMiniBoss(loadedHealth));
        assertTrue(WaveAttack.prepare(leader, loadedHealth, value -> fail(), (key, duration) -> true));
        verify(loadedHealth, never()).addPermanentModifier(any());
        var regular = mock(AttributeInstance.class);
        assertFalse(WaveAttack.isMiniBoss(regular));
        assertTrue(WaveAttack.prepare(groups.getLast(), regular, value -> fail(), (key, duration) -> true));
        verify(regular, never()).addPermanentModifier(any());
    }

    @Test
    void oldAnnouncementsWithoutRankKeepTheirOriginalRegularsEvenOnABossWave() {
        var regulars = new Wave.Group(Wave.Enemy.SPIDER, 3, Wave.From.EAST);
        var old = new Wave(10, 1, List.of(regulars));
        var data = new SiegeData(new Siege(ZOMBIES, Siege.View.preparation(center, 1000, old)));
        var saved = data.save(new CompoundTag(), null);
        saved.putInt("format", 5);
        saved.getList("groups", CompoundTag.TAG_COMPOUND).getCompound(0).remove("rank");
        var restored = SiegeData.load(saved, onFlatGround(n -> fail("no redraw")));
        restored.onJoin(team.getFirst());
        assertEquals(List.of(old), home);
    }

    @ParameterizedTest
    @CsvSource({"5,MINI_BOSS", "10,BOSS", "15,MINI_BOSS", "20,BOSS", "25,MINI_BOSS", "30,BOSS"})
    void oneAnnouncedLeaderLeavesFirstEvenAfterTwoRestarts(int number, Wave.Rank rank) {
        var data = announce(number, bound -> 1);
        var wave = home.getFirst();
        assertEquals(List.of(wave), away);
        var leader = wave.groups().getFirst();
        assertEquals(rank, leader.rank());
        assertEquals(1, leader.count());
        var regular = wave.groups().getLast();
        assertEquals(Wave.Rank.REGULAR, regular.rank());
        assertEquals(rank == Wave.Rank.BOSS ? Wave.Enemy.BREACH_GOLEM : regular.enemy(), leader.enemy());
        assertTrue(wave.groups().stream().skip(1).allMatch(g -> g.rank() == Wave.Rank.REGULAR));
        var name = rank == Wave.Rank.BOSS ? Component.translatable("entity.everdeep.breach_golem")
                : Component.translatable("everdeep.siege.mini_boss",
                        Component.translatable("entity.minecraft." + regular.enemy().name().toLowerCase(Locale.ROOT)));
        assertEquals(Component.translatable(rank == Wave.Rank.BOSS ? "everdeep.golem.entry" : "everdeep.siege.group",
                Component.translatable("everdeep.direction.north"), name, 1), SiegeMessages.group(leader));
        assertEquals(Component.translatable("everdeep.siege.enemy", name, number), SiegeMessages.enemy(leader, number));

        var loaded = reload(data);
        for (var member : team) loaded.onJoin(member);
        var siege = loaded.siege();
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertEquals(Collections.nCopies(3, wave), home);
        assertEquals(home, away);
        var deployed = new ArrayList<Wave.Group>();
        var id = new UUID(6, 1);
        assertTrue(siege.deploy(group -> {
            if (!deployed.isEmpty()) return null;
            deployed.add(group);
            return id;
        }));
        assertEquals(List.of(leader), deployed);
        var resumed = reload(loaded).siege();
        assertEquals(wave, resumed.view().orElseThrow().wave());
        assertEquals(Set.of(id), resumed.view().orElseThrow().enemies());
        assertTrue(resumed.deploy(group -> {
            deployed.add(group);
            return new UUID(6, deployed.size());
        }));
        assertFalse(resumed.deploy(group -> fail()));
        assertEquals(wave.groups().stream().flatMap(g -> Collections.nCopies(g.count(), g).stream()).toList(), deployed);
    }

    private SiegeData reload(SiegeData data) {
        return SiegeData.load(data.save(new CompoundTag(), null), onFlatGround(n -> fail("no redraw")));
    }
}
