package dev.jayse.everdeep.server;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.TickRateManager;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SiegePauseTest {
    @Test
    void freezeStopsTheWorldClockAndLeavesAnExternalFreezeIntact() {
        var timer = new TickRateManager();
        var pause = new SiegePause();
        pause.sync(timer, true);
        timer.tick();
        assertFalse(timer.runsNormally());
        pause.sync(timer, true);
        pause.sync(timer, false);
        timer.tick();
        assertTrue(timer.runsNormally());

        timer.setFrozen(true);
        pause.sync(timer, true);
        pause.sync(timer, false);
        timer.tick();
        assertFalse(timer.runsNormally());
    }

    @Test
    void queuedTickStepsWaitForManualResume() {
        var timer = new TickRateManager();
        var pause = new SiegePause();
        timer.setFrozen(true);
        timer.setFrozenTicksToRun(3);
        pause.sync(timer, true);
        timer.tick();
        assertFalse(timer.runsNormally());
        pause.sync(timer, true);
        pause.sync(timer, false);
        assertEquals(3, timer.frozenTicksToRun());
    }

    @Test
    void onlyTheManualResumeLinkCanRunDuringThePause() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        var event = new RegisterCommandsEvent(dispatcher, null, null);
        ReadyCommands.register(event);
        SiegePause.register(event);
        var click = SiegePause.control(22).getStyle().getClickEvent();
        assertNotNull(click);
        assertEquals(ClickEvent.Action.RUN_COMMAND, click.getAction());
        assertEquals("/everdeep resume 22", click.getValue());
        var result = dispatcher.parse(click.getValue().substring(1), (CommandSourceStack) null);
        assertNotNull(result.getContext().getCommand());
        assertTrue(SiegePause.isResume(result));
        assertFalse(SiegePause.isResume(dispatcher.parse("everdeep ready 22", (CommandSourceStack) null)));
        assertFalse(SiegePause.isResume(dispatcher.parse("give @s minecraft:iron_ingot", (CommandSourceStack) null)));
    }

    @Test
    void overlayIncludesSavedPhaseAndManualCommandEvenWhenChatIsHidden() {
        var phase = Component.literal("Wave 12 · 6:32");
        var text = SiegePause.overlay(phase, 31);
        var message = assertInstanceOf(TranslatableContents.class, text.getContents());
        assertArrayEquals(new Object[] {phase, "/everdeep resume 31"}, message.getArgs());
    }
}
