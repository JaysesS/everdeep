package dev.jayse.everdeep.server;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.arguments.LongArgumentType;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTickRateManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.TickRateManager;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class SiegePause {
    private final Set<UUID> closedMenus = new HashSet<>();
    private boolean frozeWorld;
    private int pendingSteps;

    void sync(TickRateManager clock, boolean paused) {
        if (paused && clock.isSteppingForward()) {
            pendingSteps = clock.frozenTicksToRun();
            if (clock instanceof ServerTickRateManager serverClock) serverClock.stopStepping();
            else clock.setFrozenTicksToRun(0);
        }
        if (!paused && pendingSteps > 0) {
            if (clock instanceof ServerTickRateManager serverClock) serverClock.stepGameIfPaused(pendingSteps);
            else clock.setFrozenTicksToRun(pendingSteps);
            pendingSteps = 0;
        }
        if (paused && !clock.isFrozen()) {
            clock.setFrozen(true);
            frozeWorld = true;
        } else if (!paused && frozeWorld) {
            clock.setFrozen(false);
            frozeWorld = false;
        }
    }

    public static boolean active(MinecraftServer server) {
        if (!server.isSameThread() || server.overworld() == null) return false;
        var data = SiegeData.get(server);
        return data.readable() && data.siege().paused();
    }

    public static boolean restricted(ServerPlayer player) {
        if (!player.server.isSameThread() || player.server.overworld() == null) return false;
        var data = SiegeData.get(player.server);
        return data.readable() && (data.siege().paused()
                || MiningWorlds.mustReturn(player, data)
                || data.siege().watchOnly(player.getUUID()));
    }

    public static boolean movementLocked(ServerPlayer player) {
        if (!restricted(player)) return false;
        var siege = SiegeData.get(player.server).siege();
        return siege.paused() || !player.isSpectator() || siege.view()
                .filter(view -> view.admission(player.getUUID()) == Siege.Admission.OBSERVER).isEmpty();
    }

    static void beforeTick(ServerTickEvent.Pre event) {
        var server = event.getServer();
        var data = SiegeData.get(server);
        if (!data.readable() || data.siege().view().isEmpty()) return;
        if (!data.siege().paused()) {
            check(server, data, SiegePlayers.online(server));
            return;
        }
        data.pause.sync(server.tickRateManager(), true);
        if (server.getTickCount() % 40 == 0 && server.getPlayerCount() > 0) {
            var view = data.siege().view().orElseThrow();
            for (var player : server.getPlayerList().getPlayers()) {
                var stage = phase(data, view, player);
                player.displayClientMessage(overlay(stage, data.siege(), SiegePlayers.member(player)), true);
            }
        }
    }

    static void check(MinecraftServer server, SiegeData data, List<Participant> online) {
        syncAfterCheck(server, data, data.siege().pauseIfNeeded(online));
    }

    static void syncAfterCheck(MinecraftServer server, SiegeData data, boolean justPaused) {
        if (justPaused) {
            data.gateRequests.clear();
            data.setDirty();
        }
        data.pause.sync(server.tickRateManager(), data.siege().paused());
    }

    // Closing an inventory can return a carried stack or drop crafting ingredients.
    public static void deferClose(ServerPlayer player) {
        SiegeData.get(player.server).pause.closedMenus.add(player.getUUID());
    }

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("everdeep").then(Commands.literal("resume")
                .then(Commands.argument("battle", LongArgumentType.longArg(Siege.FIRST_BATTLE))
                        .executes(context -> resume(context.getSource().getPlayerOrException(),
                                LongArgumentType.getLong(context, "battle"))))));
    }

    static boolean isResume(ParseResults<CommandSourceStack> command) {
        var path = command.getContext().getNodes();
        return path.size() == 3 && path.get(0).getNode().getName().equals("everdeep")
                && path.get(1).getNode().getName().equals("resume");
    }

    static void limitCommands(CommandEvent event) {
        var command = event.getParseResults();
        var source = command.getContext().getSource();
        if (source.getEntity() instanceof ServerPlayer player && restricted(player) && !isResume(command)) {
            event.setCanceled(true);
            source.sendFailure(Component.translatable(reason(SiegeData.get(player.server).siege(), player.getUUID(),
                    MiningWorlds.awaitingReturn(player) || player.level().dimension() == MiningGate.WORLD)));
        }
    }

    static String reason(Siege siege, UUID id, boolean mining) {
        if (siege.paused()) return "everdeep.pause.locked";
        if (siege.awaitingSafeReturn(id)) return "everdeep.gate.loading";
        var view = siege.view().orElse(null);
        if (view != null && view.watchOnly(id)) return SiegeMessages.admissionKey(view, id);
        return mining ? "everdeep.gate.loading" : "everdeep.admission.waiting";
    }

    private static int resume(ServerPlayer player, long battle) {
        var data = SiegeData.get(player.server);
        if (!data.readable() || !data.siege().resume(player.getUUID(), battle, SiegePlayers.online(player.server))) {
            player.sendSystemMessage(Component.translatable("everdeep.pause.denied"));
            return 0;
        }
        data.pause.sync(player.server.tickRateManager(), false);
        for (var id : data.pause.closedMenus) {
            var viewer = player.server.getPlayerList().getPlayer(id);
            if (viewer != null) viewer.closeContainer();
        }
        data.pause.closedMenus.clear();
        data.setDirty();
        return 1;
    }

    private static String resumeCommand(long battle) {
        return "/everdeep resume " + battle;
    }

    static Component overlay(Component stage, long battle) {
        return Component.translatable("everdeep.pause.overlay", stage, resumeCommand(battle));
    }

    static Component overlay(Component stage, Siege siege, Participant member) {
        return siege.canResume(member) ? overlay(stage, siege.battleId())
                : Component.translatable("everdeep.pause.overlay", stage, control(siege, member));
    }

    static Component control(Siege siege, Participant member) {
        if (siege.canResume(member)) return control(siege.battleId());
        return Component.translatable(siege.view().orElseThrow().stage() == Siege.Stage.BATTLE
                ? "everdeep.pause.await_defender" : "everdeep.pause.denied");
    }

    static Component control(long battle) {
        var click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, resumeCommand(battle));
        return Component.translatable("everdeep.pause.resume")
                .withStyle(style -> style.withColor(ChatFormatting.GREEN).withUnderlined(true).withClickEvent(click));
    }

    private static Component phase(SiegeData data, Siege.View view, ServerPlayer player) {
        if (data.awaitingEnemies()) return phase(data, view, player.getUUID());
        return SiegePlayers.loading(data.siege(), view, player.getUUID(), MiningWorlds.mustReturn(player, data))
                .orElseGet(() -> SiegeMessages.phase(view, player.getUUID()));
    }

    static Component phase(SiegeData data, Siege.View view, UUID player) {
        return data.awaitingEnemies()
                ? SiegeMessages.personal(view, player, Component.translatable("everdeep.pause.recovering", view.wave().number()))
                : SiegeMessages.phase(view, player);
    }

    static void show(ServerPlayer player, Siege.View view) {
        var data = SiegeData.get(player.server);
        var stage = phase(data, view, player);
        player.sendSystemMessage(Component.translatable("everdeep.pause.status", stage, view.health(), view.assets().coins()));
        var member = SiegePlayers.member(player);
        player.sendSystemMessage(control(data.siege(), member));
        player.displayClientMessage(overlay(stage, data.siege(), member), true);
        CoreStorage.refresh(player, view);
    }
}
