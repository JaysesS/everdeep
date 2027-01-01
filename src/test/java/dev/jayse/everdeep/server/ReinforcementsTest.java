package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ReinforcementsTest {
    private final Cell core = new Cell(-4, 70, 0);
    private final Wave wave = Wave.announce(48, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final List<Component> chat = new ArrayList<>();
    private final List<Component> defender = new ArrayList<>();
    private final List<Component> waiting = new ArrayList<>();

    private Participant player(int number, Siege.Dimension world, List<Component> bars) {
        var id = new UUID(6, number);
        var display = new SiegeDisplay(bars::add, chat::add, packet -> fail(), signal -> fail());
        var member = new Participant(id, world, true, false, notice -> {});
        return new Participant(id, world, true, false, notice -> display.send(siege, member, notice));
    }

    private Component status(String admission, String phase, int left, String time, long coins) {
        return Component.translatable("everdeep.siege.personal",
                Component.translatable("everdeep.admission." + admission),
                Component.translatable("everdeep.siege." + phase, 48, left, time, coins));
    }

    @Test
    void theDefenderAndLatecomerSeeAllRemainingEnemiesIncludingReserves() {
        var first = player(1, Siege.Dimension.OVERWORLD, defender);
        siege.onJoin(first);
        assertTrue(chat.contains(status("preparing", "preparation", 102, "15:00", 0)));
        assertTrue(siege.advance(wave.preparationTicks(), List.of(first)));
        assertTrue(chat.contains(status("defender", "battle", 102, "0:00", 0)));
        var sequence = new AtomicInteger();
        assertTrue(siege.deploy(group -> new UUID(2, sequence.incrementAndGet())));
        assertEquals(100, sequence.get());
        var second = player(2, Siege.Dimension.END, waiting);
        siege.onJoin(second);
        assertTrue(chat.contains(status("waiting", "battle", 102, "0:00", 0)));
        var online = List.of(first, second);
        long balance = 0;
        for (int deaths = 1; deaths <= 2; deaths++) {
            assertTrue(siege.enemyDied(new UUID(2, deaths), online));
            assertTrue(siege.deploy(group -> new UUID(2, sequence.incrementAndGet())));
            assertEquals(100 + deaths, sequence.get());
            assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(online));
            int left = 102 - deaths;
            long next = siege.view().orElseThrow().assets().coins();
            assertTrue(next > balance);
            assertTrue(defender.getLast().getSiblings().contains(status("defender", "battle", left, "0:00", next)));
            assertTrue(waiting.getLast().getSiblings().contains(status("waiting", "battle", left, "0:00", next)));
            balance = next;
        }
    }
}
