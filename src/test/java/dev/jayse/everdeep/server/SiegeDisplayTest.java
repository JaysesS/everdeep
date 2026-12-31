package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class SiegeDisplayTest {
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
        var display = new SiegeDisplay(shown::add, ignored -> {}, choice -> fail());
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
