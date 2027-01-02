package dev.jayse.everdeep.server;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

final class ReadyCommands {
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("everdeep")
                .then(action("ready", true)).then(action("unready", false)).then(CoreRecall.command()));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> action(String command, boolean confirm) {
        return Commands.literal(command)
                .then(Commands.argument("battle", LongArgumentType.longArg(Siege.FIRST_BATTLE))
                        .executes(context -> set(context.getSource(), LongArgumentType.getLong(context, "battle"), confirm)));
    }

    private static int set(CommandSourceStack source, long battle, boolean confirm) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            SiegePlayers.unsupported(player);
            return 0;
        }
        var siege = data.siege();
        if (!siege.ready(player.getUUID(), battle, confirm, SiegePlayers.online(player.server))) {
            source.sendFailure(Component.translatable("everdeep.ready.unchanged"));
            return 0;
        }
        data.setDirty();
        if (siege.view().orElseThrow().stage() != Siege.Stage.BATTLE) {
            var message = Component.translatable(confirm ? "everdeep.ready.confirmed" : "everdeep.ready.withdrawn",
                    player.getDisplayName(), siege.readyPlayers().size());
            for (var member : player.server.getPlayerList().getPlayers()) member.sendSystemMessage(message);
        }
        return 1;
    }

    static Component controls(long battle) {
        return Component.empty().append(link(battle, "ready", ChatFormatting.GREEN))
                .append("   ").append(link(battle, "unready", ChatFormatting.YELLOW));
    }

    private static Component link(long battle, String command, ChatFormatting color) {
        var click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/everdeep " + command + " " + battle);
        return Component.translatable("everdeep.ready." + command)
                .withStyle(style -> style.withColor(color).withUnderlined(true).withClickEvent(click));
    }
}
