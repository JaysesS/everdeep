package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RewardPackets;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

public final class SiegePlayers {
    private static final String HEARTS_SIEGE = "everdeep_hearts_siege";
    private static final ResourceLocation HEARTS = ResourceLocation.fromNamespaceAndPath("everdeep", "wave_hearts");

    public static Siege.Dimension dimension(Level level) {
        return dimension(level.dimension());
    }

    static Siege.Dimension dimension(ResourceKey<Level> dimension) {
        if (dimension == Level.OVERWORLD) return Siege.Dimension.OVERWORLD;
        if (dimension == Level.NETHER) return Siege.Dimension.NETHER;
        if (dimension == Level.END) return Siege.Dimension.END;
        if (dimension == MiningGate.WORLD) return Siege.Dimension.MINING;
        return Siege.Dimension.OTHER;
    }

    public static List<Participant> online(MinecraftServer server) {
        return server.getPlayerList().getPlayers().stream().map(SiegePlayers::member).toList();
    }

    static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        boolean fell = interceptDeath(event, data.siege(), member(player));
        if (!event.isCanceled()) return;
        player.setHealth(Siege.OBSERVER_HEALTH);
        player.stopUsingItem();
        player.clearFire();
        if (fell) ObserverReturn.watch(player, data);
    }

    static boolean interceptDeath(LivingDeathEvent event, Siege siege, Participant player) {
        boolean fell = siege.defenderDied(player);
        // Keep the original inventory on the same player, before vanilla spawns drops.
        if (siege.watchOnly(player.id())) event.setCanceled(true);
        return fell;
    }

    static void onPickup(ItemEntityPickupEvent.Pre event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (data.readable()) checkPickup(event, data.siege(), player.getUUID());
    }

    static void checkPickup(ItemEntityPickupEvent.Pre event, Siege siege, UUID id) {
        if (siege.watchOnly(id)) event.setCanPickup(TriState.FALSE);
    }

    public static void modeChanged(ServerPlayer player) {
        SiegeData.get(player.server).onModeChanged(member(player));
    }

    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        var remaining = online(player.server).stream().filter(p -> !p.id().equals(player.getUUID())).toList();
        boolean justPaused = data.onLogout(member(player), remaining, () -> data.checkpoint(player.server));
        SiegePause.syncAfterCheck(player.server, data, justPaused);
    }

    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            unsupported(player);
            return;
        }
        var persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (data.siege().clearPreviousHearts(persisted.getInt(HEARTS_SIEGE))) {
            var attribute = player.getAttribute(Attributes.MAX_HEALTH);
            if (attribute != null && attribute.hasModifier(HEARTS)) {
                attribute.removeModifier(HEARTS);
                player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
            }
        }
        restoreCondition(player, data);
        WaitingMode.login(player, data.siege());
        if (!ObserverReturn.attempt(player, data)) ObserverItems.deliver(player, data);
        data.onJoin(member(player));
    }

    private static void restoreCondition(ServerPlayer player, SiegeData data) {
        data.restoreCondition(player.getUUID(), player.getPersistentData(), player::getHealth, player::setHealth,
                () -> ObserverReturn.resetCondition(player), () -> InventoryLoss.discard(player));
    }

    public static void unsupported(ServerPlayer player) {
        player.sendSystemMessage(Component.translatable("everdeep.save.unsupported"));
    }

    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        WaitingMode.apply(player, data.siege());
        data.siege().respawn(member(player), online(player.server));
        if (data.siege().view().isPresent()) data.setDirty();
    }

    static Participant member(ServerPlayer player) {
        var display = new SiegeDisplay(view -> player.displayClientMessage(SiegeMessages.banner(view, player.getUUID()), true),
                view -> announce(player, view));
        return Participant.online(player.getUUID(), dimension(player.level()), player.isAlive(),
                player.wonGame, player.isSpectator(), MiningWorlds.awaitingReturn(player),
                () -> MiningWorlds.returnIfNeeded(player, SiegeData.get(player.server)),
                notice -> {
                    var data = SiegeData.get(player.server);
                    if (notice.paused()) {
                        if (notice.view().stage() != Siege.Stage.BATTLE) WaitingMode.apply(player, data.siege());
                        SiegePause.show(player, notice.view());
                        return;
                    }
                    if (SiegeDisplay.recount(data, notice, player.getUUID(), player::sendSystemMessage,
                            message -> player.displayClientMessage(message, true))) return;
                    if (notice.announcement()) {
                        beforeAnnouncement(notice.view(), player.getUUID(), () -> WaitingMode.apply(player, data.siege()),
                                () -> applyHearts(player, player, notice.view()), () -> restoreCondition(player, data));
                    }
                    var loading = loading(data.siege(), notice.view(), player.getUUID(), MiningWorlds.mustReturn(player, data));
                    if (loading.isPresent()) {
                        player.displayClientMessage(loading.get(), true);
                        return;
                    }
                    display.accept(notice);
                    CoreRepairs.refresh(player, notice.view());
                    CoreStorage.refresh(player, notice.view());
                    RewardPackets.update(player, notice.view(), notice.announcement());
                });
    }

    static Optional<Component> loading(Siege siege, Siege.View view, UUID id, boolean returningMiner) {
        if (view.stage() == Siege.Stage.DEFEAT) return Optional.empty();
        if (siege.awaitingSafeReturn(id) || view.stage() == Siege.Stage.PREPARATION && returningMiner) {
            return Optional.of(SiegeMessages.loading(view));
        }
        return Optional.empty();
    }

    static void beforeAnnouncement(Siege.View view, UUID id, Runnable syncMode, Runnable hearts, Runnable settleLoss) {
        hearts.run();
        if (view.stage() == Siege.Stage.DEFEAT) settleLoss.run();
        // Fallen defenders enter spectator mode after the cursor has been secured.
        if (view.stage() != Siege.Stage.BATTLE || view.admission(id) == Siege.Admission.WAITING) syncMode.run();
    }

    private static void announce(ServerPlayer player, Siege.View view) {
        if (view.stage() == Siege.Stage.DEFEAT) {
            player.sendSystemMessage(SiegeMessages.phase(view, player.getUUID()));
            return;
        }
        if (view.stage() == Siege.Stage.PREPARATION && view.rewards().last() != null) {
            player.sendSystemMessage(SiegeMessages.result(view));
        }
        var center = view.center();
        player.sendSystemMessage(Component.translatable("everdeep.core.status",
                center.x(), center.y(), center.z(), view.health()));
        player.sendSystemMessage(SiegeMessages.phase(view, player.getUUID()));
        if (view.stage() != Siege.Stage.REWARD) {
            for (var group : view.wave().groups()) player.sendSystemMessage(SiegeMessages.group(group));
        }
        if (view.stage() == Siege.Stage.PREPARATION && view.ticksLeft() > 0) {
            player.sendSystemMessage(ReadyCommands.controls(SiegeData.get(player.server).siege().battleId()));
        }
    }

    static void onClone(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        data.repairs.cancel(data, player.getUUID());
        CoreStorage.forget(data, player.getUUID());
        data.siege().view().ifPresent(view ->
                applyHearts(player, event.isWasDeath() ? player : event.getOriginal(), view));
    }

    static void applyHearts(ServerPlayer player, Player source, Siege.View view) {
        var attribute = player.getAttribute(Attributes.MAX_HEALTH);
        var original = source.getAttribute(Attributes.MAX_HEALTH);
        if (attribute == null || original == null) return;
        var previous = original.getModifier(HEARTS);
        double was = previous == null ? 0 : previous.amount();
        var equipped = attribute.getModifier(HEARTS);
        double currentExtra = equipped == null ? 0 : equipped.amount();
        view.applyHearts(player.getUUID(), source.getHealth(), was, currentExtra, player.isAlive()).ifPresent(next -> {
            if (next.extra() == 0) {
                attribute.removeModifier(HEARTS);
            } else {
                attribute.addOrReplacePermanentModifier(
                        new AttributeModifier(HEARTS, next.extra(), AttributeModifier.Operation.ADD_VALUE));
                var persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
                persisted.putInt(HEARTS_SIEGE, SiegeData.get(player.server).siege().history().defeats());
                player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
            }
            player.setHealth((float) next.health());
        });
    }
}
