package dev.jayse.everdeep.server;

import com.mojang.brigadier.CommandDispatcher;
import java.util.List;
import java.util.Objects;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReadyCommandsTest {
    @Test
    void bothLinksCarryTheAnnouncedBattleAndUseRegisteredCommands() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        ReadyCommands.register(new RegisterCommandsEvent(dispatcher, null, null));
        var clicks = ReadyCommands.controls(37).getSiblings().stream()
                .map(link -> link.getStyle().getClickEvent()).filter(Objects::nonNull).toList();
        assertEquals(List.of("/everdeep ready 37", "/everdeep unready 37"),
                clicks.stream().map(ClickEvent::getValue).toList());
        for (var click : clicks) {
            assertEquals(ClickEvent.Action.RUN_COMMAND, click.getAction());
            var result = dispatcher.parse(click.getValue().substring(1), (CommandSourceStack) null);
            assertFalse(result.getReader().canRead());
            assertNotNull(result.getContext().getCommand());
        }
    }
}
