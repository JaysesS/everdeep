package dev.jayse.everdeep.network;

import com.google.gson.JsonParser;
import dev.jayse.everdeep.network.ResearchPackets.Menu;
import dev.jayse.everdeep.network.ResearchPackets.Request;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Research;
import dev.jayse.everdeep.siege.Siege;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Research.Technology.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ResearchPacketsTest {
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.MINING, true, false, n -> {});
    private final List<Participant> online = List.of(one, two);
    private final Siege siege = new Siege(ZOMBIES, null, 2, new Siege.History(1, 0, 0, 0, Set.of(), 1), Set.of());

    private Request send(Request request) {
        var buffer = Unpooled.buffer();
        try {
            Request.CODEC.encode(buffer, request);
            var received = Request.CODEC.decode(buffer);
            assertEquals(request, received);
            assertEquals(0, buffer.readableBytes());
            return received;
        } finally {
            buffer.release();
        }
    }

    private Menu receive(Participant player, boolean show) {
        var menu = Menu.from(siege, player, show);
        var buffer = Unpooled.buffer();
        try {
            Menu.CODEC.encode(buffer, menu);
            var received = Menu.CODEC.decode(buffer);
            assertEquals(menu, received);
            assertEquals(0, buffer.readableBytes());
            return received;
        } finally {
            buffer.release();
        }
    }

    @Test
    void theServerReceivesOnlyAProposalOrAnAnswerAndReportsTheWorldAndPersonalSelection() {
        assertTrue(send(Request.OPEN).open());
        var initial = receive(one, true);
        assertEquals(initial, receive(two, true));
        assertTrue(initial.show());
        assertTrue(initial.available(LONG_SHOT));
        assertFalse(send(new Request(0, 300, 0, 0)).apply(siege, one.id(), online));
        var proposed = send(initial.propose(LONG_SHOT));
        assertTrue(proposed.apply(siege, one.id(), online));
        assertFalse(send(initial.propose(RESERVES)).apply(siege, two.id(), online));
        var voting = receive(two, false);
        assertFalse(voting.show());
        assertFalse(voting.available(RESERVES));
        assertTrue(voting.canVote());
        assertEquals(60, voting.ballot().seconds());
        assertEquals(LONG_SHOT.name(), voting.ballot().target());
        assertFalse(send(new Request(voting.revision(), -1, 17, 1)).apply(siege, two.id(), online));
        var first = send(voting.vote(false, 0));
        var second = send(voting.vote(true, first.number()));
        assertTrue(first.apply(siege, two.id(), online));
        assertTrue(second.apply(siege, two.id(), online));
        assertFalse(first.apply(siege, two.id(), online));
        siege.advance(100, online);
        var other = receive(one, false);
        var mine = receive(two, false);
        assertEquals(55, mine.ballot().seconds());
        assertEquals(55, other.ballot().seconds());
        assertEquals(0, other.ballot().answer());
        assertEquals(1, mine.ballot().answer());
        assertEquals(3, mine.vote(false, 0).number());
        assertTrue(send(other.vote(true, 0)).apply(siege, one.id(), online));
        var result = receive(one, false);
        assertEquals(result, receive(two, false));
        assertEquals(0, result.points());
        assertTrue(result.learned().contains(LONG_SHOT.name()));
        assertFalse(result.canVote());
        assertFalse(result.available(FORTIFICATION));
        assertFalse(proposed.apply(siege, one.id(), online));
    }

    @Test
    void aSpectatorCanInspectButCannotAct() {
        var viewer = new Participant(two.id(), two.dimension(), true, true, n -> {});
        var menu = receive(viewer, true);
        assertEquals(Research.Access.SPECTATOR.name(), menu.access());
        assertFalse(menu.available(LONG_SHOT));
        assertTrue(receive(one, true).propose(LONG_SHOT).apply(siege, one.id(), online));
        assertFalse(receive(viewer, true).canVote());
        var watching = receive(viewer, true);
        assertTrue(watching.showTree());
        assertEquals(60, watching.ballot().seconds());
        assertEquals(LONG_SHOT.name(), watching.ballot().target());
        assertFalse(receive(one, true).showTree());
        assertFalse(receive(one, false).vote(true, 0).apply(siege, two.id(), List.of(one, viewer)));
    }

    @Test
    void bothLanguagesNameEveryTechnologyAndExplainEveryRestriction() throws IOException {
        for (String language : List.of("ru_ru", "en_us")) {
            try (var input = getClass().getResourceAsStream("/assets/everdeep/lang/" + language + ".json")) {
                assertNotNull(input);
                var texts = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                for (var tech : Research.Technology.values()) assertTrue(texts.has(ResearchPackets.title(tech)));
                for (var branch : Research.Branch.values()) assertTrue(texts.has(ResearchPackets.branchTitle(branch)));
                assertTrue(texts.has("everdeep.research.missing"));
                assertTrue(texts.has("everdeep.research.pending"));
                for (var access : Research.Access.values()) assertTrue(texts.has(ResearchPackets.accessKey(access.name())));
                for (String key : List.of("proposed", "learned", "rejected", "cancelled", "yes", "no", "points", "title")) {
                    assertTrue(texts.has("everdeep.research." + key), key);
                }
                assertTrue(texts.has("key.everdeep.research"));
            }
        }
    }
}
