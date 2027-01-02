package dev.jayse.everdeep.server;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

final class CoreRecall {
    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("return")
                .executes(context -> run(context.getSource(), Siege.NO_BATTLE, 0))
                .then(Commands.argument("battle", LongArgumentType.longArg(Siege.FIRST_BATTLE))
                        .then(Commands.argument("used", LongArgumentType.longArg(0))
                                .executes(context -> run(context.getSource(), LongArgumentType.getLong(context, "battle"),
                                        LongArgumentType.getLong(context, "used")))));
    }

    private static int run(CommandSourceStack source, long battle, long used) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            SiegePlayers.unsupported(player);
            return 0;
        }
        var member = SiegePlayers.member(player);
        return execute(data.siege(), member, battle, used, point -> SafeTravel.inspect(player, point),
                point -> move(player, member, point), () -> {
                    data.gateRequests.remove(member.id());
                    MiningWorlds.returned(player);
                    data.checkpoint(player.server);
                }, player::sendSystemMessage) ? 1 : 0;
    }

    private static boolean move(ServerPlayer player, Participant member, ReturnPoint point) {
        return player.server.getPlayerList().getPlayer(member.id()) == player && player.connection.isAcceptingMessages()
                && player.isAlive() && !player.isSpectator() && !player.isChangingDimension() && !player.isSleeping()
                && !MiningWorlds.awaitingReturn(player) && SiegePlayers.dimension(player.level()) == member.dimension()
                && SafeTravel.move(player, point);
    }

    static boolean execute(Siege siege, Participant player, long battle, long used,
                           Function<ReturnPoint, ReturnPoint.Landing> inspect, Predicate<ReturnPoint> teleport,
                           Runnable checkpoint, Consumer<Component> chat) {
        var trip = siege.recall(player);
        if (trip.isEmpty()) {
            chat.accept(Component.translatable("everdeep.recall.unavailable"));
            return false;
        }
        if (battle == Siege.NO_BATTLE || trip.get().remaining() == 0) {
            chat.accept(control(trip.get()));
            return false;
        }
        var target = siege.returnToCore(player, battle, used, inspect, teleport);
        if (target.isPresent()) {
            checkpoint.run();
            var pos = target.get().feet();
            chat.accept(Component.translatable("everdeep.recall.arrived", pos.x(), pos.y(), pos.z()));
        } else {
            boolean stale = battle != trip.get().battle() || used != trip.get().used();
            chat.accept(Component.translatable(stale ? "everdeep.recall.stale" : "everdeep.recall.blocked"));
        }
        siege.recall(player).ifPresent(next -> chat.accept(control(next)));
        return target.isPresent();
    }

    static Component control(Siege.Recall trip) {
        var core = trip.core();
        var text = Component.translatable("everdeep.recall.status", core.x(), core.y(), core.z(), trip.remaining());
        if (trip.remaining() == 0) return text;
        var click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/everdeep return " + trip.battle() + " " + trip.used());
        return text.append(" ").append(Component.translatable("everdeep.recall.use").withStyle(style ->
                style.withColor(ChatFormatting.AQUA).withUnderlined(true).withClickEvent(click)));
    }
}
