package dev.jayse.everdeep.network;

import com.google.gson.JsonParser;
import dev.jayse.everdeep.network.RewardPackets.Choice;
import dev.jayse.everdeep.network.RewardPackets.Vote;
import dev.jayse.everdeep.siege.PermanentRewards.Reward;
import dev.jayse.everdeep.siege.WaveRewards.Bonus;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RewardDeliveryTest {
    @Test
    void aChoiceWaitsForCreditsAndContainersToClose() {
        var options = List.of("HEART", "CORE", "DAMAGE");
        var empty = new Vote(2L, 1, -1, 0);
        assertFalse(new Choice(empty, 60, options, true).shouldShow(false, false));
        assertTrue(new Choice(empty, 59, options, false).shouldShow(true, false));
    }

    @Test
    void aPortalMayInterruptTheVoteButTheNextUpdateCanRestoreIt() {
        var update = new Choice(new Vote(2L, 1, 1, 1), 32, List.of("CORE", "HEART", "DAMAGE"), false);
        assertTrue(update.shouldShow(true, false));
        assertFalse(update.shouldShow(true, true));
        var closed = Choice.closed(2L, 1);
        assertEquals(new Choice(new Vote(2L, 1, -1, 0), 0, List.of(), false), closed);
        assertFalse(closed.shouldShow(true, false));
    }

    @Test
    void permanentChoiceAndReplyKeepTheirRoundAndUseExistingRecipeNames() throws IOException {
        var choice = new Choice(new Vote(3, 10, 0, 7, 2), 27,
                java.util.Arrays.stream(Reward.values()).map(Enum::name).toList(), false, 3);
        var buffer = Unpooled.buffer();
        try {
            Choice.CODEC.encode(buffer, choice);
            var decoded = Choice.CODEC.decode(buffer);
            assertEquals(choice, decoded);
            Vote.CODEC.encode(buffer, decoded.vote(3));
            assertEquals(new Vote(3, 10, 3, 8, 2), Vote.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
        for (var language : List.of("ru_ru", "en_us")) {
            try (var input = getClass().getResourceAsStream("/assets/everdeep/lang/" + language + ".json")) {
                assertNotNull(input);
                var texts = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                for (int i = 0; i < choice.options().size(); i++) {
                    for (String key : List.of(choice.title(i), choice.description(i))) {
                        assertTrue(texts.has(key), key);
                        assertFalse(texts.get(key).getAsString().isBlank());
                    }
                }
            }
        }
    }

    @Test
    void choiceAndVoteCarryTheBallotAcrossTheWireAndBothLanguagesExplainAllBonuses() throws IOException {
        var shown = new Choice(new Vote(9000000000L, 2, 2, 19), 55, List.of("WALL", "HEART", "DISCOUNT"), true);
        var buffer = Unpooled.buffer();
        try {
            Choice.CODEC.encode(buffer, shown);
            var received = Choice.CODEC.decode(buffer);
            assertEquals(shown, received);
            assertEquals(0, buffer.readableBytes());
            Vote.CODEC.encode(buffer, received.vote(1));
            assertEquals(new Vote(shown.ballot(), 2, 1, 20), Vote.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
        for (var language : List.of("ru_ru", "en_us")) {
            try (var input = getClass().getResourceAsStream("/assets/everdeep/lang/" + language + ".json")) {
                assertNotNull(input);
                var texts = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                for (var option : Bonus.values()) {
                    var choice = new Choice(new Vote(2, 1, -1, 0), 60, List.of(option.name()), true);
                    var key = choice.description(0);
                    assertTrue(texts.has(key), key);
                    assertFalse(texts.get(key).getAsString().isBlank());
                    assertTrue(texts.has(key + ".title"), key);
                    assertFalse(texts.get(key + ".title").getAsString().isBlank());
                }
                assertTrue(texts.get("everdeep.reward.duration").getAsString().length() > 5);
            }
        }
    }
}
