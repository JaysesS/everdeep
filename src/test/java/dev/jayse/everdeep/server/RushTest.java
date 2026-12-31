package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RushTest {
    private static final Cell CORE = new Cell(-4, 70, 0);
    private final Defender home = new Defender(1, Siege.Dimension.OVERWORLD);
    private final Defender away = new Defender(2, Siege.Dimension.END);

    private static class Defender {
        final UUID id;
        final Siege.Dimension world;
        final List<Component> chat = new ArrayList<>();
        final List<Component> bars = new ArrayList<>();

        Defender(int id, Siege.Dimension world) {
            this.id = new UUID(6, id);
            this.world = world;
        }

        Participant member(Siege siege) {
            var display = new SiegeDisplay(bars::add, chat::add, packet -> {}, alert -> {});
            var member = new Participant(id, world, true, false, notice -> {});
            return new Participant(id, world, true, false, notice -> display.send(siege, member, notice));
        }

        void checkAndClear(Wave wave) {
            var rush = Component.translatable("everdeep.siege.rush", wave.rushPercent());
            var messages = chat.stream().filter(RushTest::isRush).toList();
            var shown = bars.getLast().getSiblings();
            assertEquals(wave.rushPercent() > 0 ? List.of(rush) : List.of(), messages);
            assertEquals(messages, shown.stream().filter(RushTest::isRush).toList());
            for (var group : wave.groups()) {
                assertTrue(chat.contains(SiegeMessages.group(group)));
                assertTrue(shown.contains(SiegeMessages.group(group)));
            }
            chat.clear();
            bars.clear();
        }
    }

    private static boolean isRush(Component message) {
        return message.getContents() instanceof TranslatableContents text && text.getKey().equals("everdeep.siege.rush");
    }

    private List<Participant> team(Siege siege) {
        return List.of(home.member(siege), away.member(siege));
    }

    private Wave.Planner planner(int draw) {
        var index = new AtomicInteger();
        return new Wave.Planner(n -> index.getAndIncrement() % n, p -> p, (x, z) -> true, p -> null, n -> draw);
    }

    private SiegeData reload(SiegeData data) {
        var fixed = new Wave.Planner(n -> fail("roster redraw"), p -> p, (x, z) -> true, p -> null,
                n -> fail("event redraw"));
        return SiegeData.load(data.save(new CompoundTag(), null), fixed);
    }

    private SiegeData place(int draw) {
        var data = new SiegeData(planner(draw));
        var target = new Siege.Target(CORE, new Cell(-4, 69, 0));
        assertEquals(Siege.Placement.PLACED, data.siege().placeCore(target, Siege.Dimension.OVERWORLD, true, target,
                new Siege.Site() {
                    public boolean freeAndSupported(Cell part) { return true; }
                    public boolean install(List<Cell> parts) { return true; }
                }, team(data.siege())));
        return data;
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void theFirstAnnouncementSurvivesRejoinsAndRestartsDuringPreparationAndBattle(int draw) {
        var original = place(draw);
        var wave = original.siege().view().orElseThrow().wave();
        assertEquals(draw == 0, wave.rushPercent() > 0);
        home.checkAndClear(wave);
        away.checkAndClear(wave);
        var saved = reload(original);
        assertEquals(wave, saved.siege().view().orElseThrow().wave());
        var players = team(saved.siege());
        players.forEach(saved::onJoin);
        home.checkAndClear(wave);
        away.checkAndClear(wave);
        assertTrue(saved.siege().advance(wave.preparationTicks(), players));
        home.checkAndClear(wave);
        away.checkAndClear(wave);
        var restored = reload(saved);
        assertEquals(wave, restored.siege().view().orElseThrow().wave());
        team(restored.siege()).forEach(restored::onJoin);
        home.checkAndClear(wave);
        away.checkAndClear(wave);
    }

    @ParameterizedTest
    @CsvSource({"5,0", "10,0", "11,1"})
    void theRosterHasNoEventLineForLeadersOrAMiss(int number, int draw) {
        var wave = Wave.announce(number, 2, CORE, planner(draw));
        assertEquals(0, wave.rushPercent());
        var siege = new Siege(planner(draw), Siege.View.preparation(CORE, 1000, wave));
        team(siege).forEach(siege::onJoin);
        home.checkAndClear(wave);
        away.checkAndClear(wave);
    }

    @Test
    void everyNewArrivalGetsTheSavedSpeedOnceEvenAfterARestartMidGroup() {
        var data = place(0);
        var siege = data.siege();
        var wave = siege.view().orElseThrow().wave();
        assertTrue(wave.rushPercent() > 0);
        assertTrue(siege.advance(wave.preparationTicks(), team(siege)));
        var deployed = new ArrayList<Wave.Group>();
        var firstSpeed = mock(AttributeInstance.class);
        var firstId = new UUID(7, 1);
        assertTrue(siege.deploy(group -> {
            if (!deployed.isEmpty()) return null;
            WaveAttack.accelerate(wave, firstSpeed);
            deployed.add(group);
            return firstId;
        }));
        var modifier = ArgumentCaptor.forClass(AttributeModifier.class);
        verify(firstSpeed).addPermanentModifier(modifier.capture());
        var original = modifier.getValue();
        assertEquals(AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, original.operation());
        assertEquals(wave.rushPercent() / 100.0, original.amount());
        var persisted = AttributeModifier.load(original.save());
        assertEquals(original, persisted);
        var speed = mock(AttributeInstance.class);
        when(speed.hasModifier(persisted.id())).thenReturn(true);
        var loaded = reload(data);
        var active = loaded.siege();
        team(active).forEach(loaded::onJoin);
        var battle = active.view().orElseThrow();
        assertTrue(battle.enemies().contains(firstId));
        assertEquals(wave, battle.wave());
        WaveAttack.accelerate(battle.wave(), speed);
        verify(speed, never()).addPermanentModifier(any());
        assertTrue(active.deploy(group -> {
            var nextSpeed = mock(AttributeInstance.class);
            WaveAttack.accelerate(battle.wave(), nextSpeed);
            verify(nextSpeed).addPermanentModifier(original);
            deployed.add(group);
            return new UUID(7, deployed.size());
        }));
        assertEquals(wave.count(), deployed.size());
        assertEquals(wave.groups().stream().map(Wave.Group::enemy).toList(),
                deployed.stream().map(Wave.Group::enemy).distinct().toList());
    }

    @ParameterizedTest
    @CsvSource({"1,1", "5,0", "10,0"})
    void noSpeedModifierIsAppliedWithoutTheAnnouncedEvent(int number, int draw) {
        var wave = Wave.announce(number, 2, CORE, planner(draw));
        var speed = mock(AttributeInstance.class);
        WaveAttack.accelerate(wave, speed);
        verifyNoInteractions(speed);
    }

    @Test
    void theRewardAndTheNextOrdinaryWaveNoLongerAnnounceTheRush() {
        var active = place(0);
        var wave = active.siege().view().orElseThrow().wave();
        assertTrue(wave.rushPercent() > 0);
        var data = SiegeData.load(active.save(new CompoundTag(), null), planner(1));
        var siege = data.siege();
        var players = team(siege);
        home.checkAndClear(wave);
        away.checkAndClear(wave);
        assertTrue(siege.advance(wave.preparationTicks(), players));
        home.checkAndClear(wave);
        away.checkAndClear(wave);
        var ids = new AtomicInteger();
        assertTrue(siege.deploy(group -> new UUID(7, ids.incrementAndGet())));
        for (var enemy : siege.view().orElseThrow().enemies()) assertTrue(siege.enemyDied(enemy, players));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(players));
        for (var defender : List.of(home, away)) {
            assertTrue(defender.chat.stream().noneMatch(RushTest::isRush));
            assertTrue(defender.bars.getLast().getSiblings().stream().noneMatch(RushTest::isRush));
        }
        for (var player : players) assertTrue(siege.vote(1, player.id(), WaveRewards.Bonus.CORE, players, n -> fail()));
        var next = siege.view().orElseThrow().wave();
        assertEquals(2, next.number());
        assertEquals(0, next.rushPercent());
        home.checkAndClear(next);
        away.checkAndClear(next);
    }

    @Test
    void existingAnnouncementsHaveNoEventByDefault() {
        var saved = place(1).save(new CompoundTag(), null);
        saved.remove("rushPercent");
        var loaded = SiegeData.load(saved, planner(0));
        assertEquals(0, loaded.siege().view().orElseThrow().wave().rushPercent());
    }
}
