package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RewardPackets;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.dryGround;
import static org.junit.jupiter.api.Assertions.*;

class SiegeDisplayTest {
    @Test
    void bothDefendersReadOneSharedTargetWithoutNestingThePreviousName() {
        var enemy = SiegeMessages.enemy(new Wave.Group(Wave.Enemy.SKELETON, 1, Wave.From.NORTH), 6);
        var first = Component.literal("Alexis");
        var second = Component.literal("Sam");
        var pursuing = SiegeMessages.target(enemy, first);
        var switched = SiegeMessages.target(pursuing, second);
        var copy = SiegeMessages.target(enemy, second);
        assertEquals(copy, switched);
        assertEquals(copy, SiegeMessages.target(switched, second));
        var label = assertInstanceOf(TranslatableContents.class, switched.getContents());
        assertEquals("everdeep.siege.target", label.getKey());
        assertArrayEquals(new Object[]{enemy, second}, label.getArgs());
        var core = SiegeMessages.target(switched, null);
        var current = assertInstanceOf(TranslatableContents.class, core.getContents());
        assertArrayEquals(new Object[]{enemy, Component.translatable("block.everdeep.base_core")}, current.getArgs());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void heartAndResultReachEachDefenderBeforeThePortalLoads(boolean timedOut) {
        var first = new RewardRecipient(1, Siege.Dimension.END);
        var second = new RewardRecipient(2, Siege.Dimension.OVERWORLD);
        var center = new Cell(1, 66, 1);
        var wave = Wave.announce(1, 2, center, ZOMBIES);
        var choice = new Siege.View(center, 1000, wave, 20, Siege.Stage.REWARD, Set.of(first.id, second.id),
                Set.of(), wave.count(), Map.of(), WaveRewards.NONE, BaseAssets.EMPTY);
        var planner = dryGround(n -> fail(), p -> p, (x, z) -> false);
        var siege = new Siege(planner, choice, 2);
        var data = new SiegeData(siege);
        var team = List.of(first.member(data), second.member(data));
        if (timedOut) {
            siege.advanceVote(20, team, n -> choice.rewards().options().indexOf(WaveRewards.Bonus.HEART));
        } else {
            assertTrue(siege.vote(1, first.id, WaveRewards.Bonus.HEART, team, n -> fail()));
            assertTrue(siege.vote(1, second.id, WaveRewards.Bonus.HEART, team, n -> fail()));
        }
        var closed = siege.view().orElseThrow();
        assertTrue(closed.awaitingPortal());
        assertEquals(WaveRewards.Bonus.HEART, closed.rewards().last());
        assertEquals(1, closed.rewards().count(WaveRewards.Bonus.HEART));
        int extra = closed.rewards().extraHealth();
        assertTrue(extra > 0);
        var awarded = new WaveRewards.Health(17 + extra, extra);
        var result = Component.translatable("everdeep.reward.result", Component.translatable("everdeep.reward.heart"));
        for (var player : List.of(first, second)) {
            assertEquals(awarded, player.health);
            assertEquals(List.of(result), player.chat);
            assertTrue(player.bar.getLast().getSiblings().contains(result));
            assertEquals(new RewardPackets.Choice(1, 0, List.of(), -1, false), player.packets.getLast());
            player.packets.clear();
        }
        var loaded = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var returned = List.of(first.member(loaded), second.member(loaded));
        if (timedOut) {
            assertTrue(loaded.siege().pauseIfNeeded(List.of()));
            returned.forEach(loaded::onJoin);
            assertTrue(loaded.siege().resume(first.id, loaded.siege().battleId(), returned));
        }
        loaded.siege().advanceVote(1, returned, n -> fail());
        var preparation = loaded.siege().view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, preparation.stage());
        for (var player : List.of(first, second)) {
            assertEquals(awarded, player.health);
            assertEquals(1, player.chat.stream().filter(result::equals).count());
            assertTrue(player.chat.contains(SiegeMessages.group(preparation.wave().groups().getFirst())));
            assertTrue(player.packets.stream().noneMatch(packet -> packet.shouldShow(true, false)));
            if (!timedOut) assertTrue(player.packets.isEmpty());
        }
    }

    private static class RewardRecipient {
        final UUID id;
        final Siege.Dimension dimension;
        final List<Component> chat = new ArrayList<>();
        final List<Component> bar = new ArrayList<>();
        final List<RewardPackets.Choice> packets = new ArrayList<>();
        WaveRewards.Health health = new WaveRewards.Health(17, 0);

        RewardRecipient(int number, Siege.Dimension dimension) {
            this.id = new UUID(2, number);
            this.dimension = dimension;
        }

        Participant member(SiegeData data) {
            var display = new SiegeDisplay(bar::add, chat::add, packets::add, alert -> fail());
            var current = new Participant(id, dimension, true, false, n -> {});
            return new Participant(id, dimension, true, false, notice ->
                    display.deliver(data, notice, () -> current, () -> {},
                            () -> health = notice.view().applyHearts(id, health.health(), health.extra(),
                                    health.extra(), true).orElse(health), () -> fail()));
        }
    }

    @Test
    void everyoneSeesTheSamePhaseWithTheirOwnAdmissionEvenOnPause() {
        var center = new Cell(1, 66, 1);
        var wave = Wave.announce(1, 2, center, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(center, 1000, wave));
        var one = new Participant(new UUID(1, 1), Siege.Dimension.END, true, false, ignored -> {});
        var two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        var guest = new UUID(1, 3);
        var preparing = siege.view().orElseThrow();
        assertStatus(preparing, guest, "preparing", "preparation");
        siege.advance(preparing.ticksLeft(), List.of(one, two));
        siege.defenderDied(two.id());
        assertEquals("everdeep.admission.observer", SiegePause.reason(siege, two.id(), false));
        assertEquals("everdeep.admission.waiting", SiegePause.reason(siege, guest, false));
        siege.disconnected(one, List.of(two));
        assertTrue(siege.paused());
        var battle = siege.view().orElseThrow();
        assertStatus(battle, guest, "waiting", "battle");
        assertStatus(battle, one.id(), "defender", "battle");
        assertStatus(battle, two.id(), "observer", "battle");
    }

    private void assertStatus(Siege.View view, UUID player, String admission, String phase) {
        var status = SiegeMessages.phase(view, player);
        var parts = assertInstanceOf(TranslatableContents.class, status.getContents()).getArgs();
        assertEquals("everdeep.admission." + admission, translation((Component) parts[0]));
        assertEquals("everdeep.siege." + phase, translation((Component) parts[1]));
    }

    private String translation(Component message) {
        return assertInstanceOf(TranslatableContents.class, message.getContents()).getKey();
    }

    @Test
    void victoryEndsViewingWithoutGivingTheNewcomerAVote() {
        var center = new Cell(1, 66, 1);
        var wave = new Wave(1, 1, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
        var siege = new Siege(ZOMBIES, Siege.View.preparation(center, 1000, wave));
        var one = new Participant(new UUID(1, 1), Siege.Dimension.END, true, false, ignored -> {});
        var guest = new UUID(1, 3);
        var team = List.of(one);
        siege.advance(wave.preparationTicks(), team);
        assertTrue(siege.view().orElseThrow().watchOnly(guest));
        var enemy = new UUID(9, 9);
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var reward = siege.view().orElseThrow();
        assertFalse(reward.watchOnly(guest));
        assertStatus(reward, guest, "waiting", "reward");
        assertStatus(reward, one.id(), "voter", "reward");
    }

    @Test
    void hiddenChatStillReceivesTheFullAnnouncementOnJoinAndAtBattleStart() {
        var center = new Cell(1, 66, 1);
        var wave = Wave.announce(1, 1, center, ZOMBIES);
        var preparation = Siege.View.preparation(center, 1000, wave);
        var siege = new Siege(ZOMBIES, preparation);
        var shown = new ArrayList<Component>();
        var display = new SiegeDisplay(shown::add, ignored -> {}, choice -> fail(), alert -> fail());
        var member = new Participant(new UUID(1, 2), Siege.Dimension.END, true, false, n -> {});
        var player = new Participant(member.id(), member.dimension(), true, false,
                notice -> display.send(siege, member, notice));
        siege.onJoin(player);
        assertEquals(List.of(SiegeMessages.banner(preparation, player.id())), shown);
        siege.advance(preparation.ticksLeft(), List.of(player));
        var battle = siege.view().orElseThrow();
        assertEquals(Siege.Stage.BATTLE, battle.stage());
        assertEquals(wave.groups(), battle.wave().groups());
        assertEquals(SiegeMessages.banner(battle, player.id()), shown.getLast());
        assertTrue(shown.getLast().getSiblings().contains(SiegeMessages.group(wave.groups().getFirst())));
        shown.clear();
        siege.onJoin(player);
        assertEquals(List.of(SiegeMessages.banner(battle, player.id())), shown);
    }
}
