package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.ResearchPackets;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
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
import net.neoforged.neoforge.network.PacketDistributor;

public final class SiegePlayers {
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
        SiegeData.get(player.server).waitingMode.changed(member(player),
                player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG), online(player.server));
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
        var attribute = player.getAttribute(Attributes.MAX_HEALTH);
        var equipped = attribute == null ? null : attribute.getModifier(HEARTS);
        if (equipped != null && data.clearPreviousHearts(player.getPersistentData(), equipped.amount())) {
            attribute.removeModifier(HEARTS);
            player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
        }
        restoreCondition(player, data);
        ShopDelivery.recover(player, data);
        data.waitingMode.login(player);
        if (!ObserverReturn.attempt(player, data)) ObserverItems.deliver(player, data);
        data.onJoin(member(player), online(player.server));
        if (data.siege().research().open()) {
            player.sendSystemMessage(ResearchPackets.message(data.siege(), Participant.Event.RESEARCH_OPEN));
        }
        RecipeAccess.sync(data.siege(), player);
        if (data.siege().view().isPresent()) SiegeDisplay.progress(data.siege(), player::sendSystemMessage);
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
        if (data.siege().lastDefeat().isPresent()) restoreCondition(player, data);
        data.waitingMode.apply(player);
        data.siege().respawn(member(player), online(player.server));
        ShopDelivery.recover(player, data);
        if (data.siege().view().isPresent()) data.setDirty();
    }

    public static Participant member(ServerPlayer player) {
        var display = new SiegeDisplay(message -> player.displayClientMessage(message, true), player::sendSystemMessage,
                choice -> PacketDistributor.sendToPlayer(player, choice),
                signal -> PacketDistributor.sendToPlayer(player, signal),
                menu -> PacketDistributor.sendToPlayer(player, menu));
        return Participant.online(player.getUUID(), dimension(player.level()), player.isAlive(),
                player.wonGame, player.isSpectator(), MiningWorlds.awaitingReturn(player),
                () -> MiningWorlds.returnIfNeeded(player, SiegeData.get(player.server)),
                notice -> {
                    var data = SiegeData.get(player.server);
                    data.beforeRewardNotice(notice, () -> data.checkpoint(player.server));
                    if (RecipeAccess.refreshAfter(notice)) RecipeAccess.sync(data.siege(), player);
                    display.deliver(data, notice, () -> member(player),
                            () -> data.waitingMode.apply(player),
                            () -> applyHearts(player, player, data.siege()), () -> restoreCondition(player, data));
                    if (notice.announcement() || notice.paused() || notice.event() == Participant.Event.ACCESS
                            || notice.event() == Participant.Event.PERMANENT_RESULT || notice.boss() != null) {
                        PacketDistributor.sendToPlayer(player, ResearchPackets.Menu.from(data.siege(), member(player), false));
                    }
                    if (notice.boss() != null || notice.permanent() || notice.research()
                            || data.awaitingEnemies() && !notice.paused()) return;
                    if (!notice.paused()) CoreRepairs.refresh(player, notice.view());
                    CoreStorage.refresh(player, notice.view());
                });
    }

    static void beforeAnnouncement(Siege.View view, UUID id, Runnable syncMode, Runnable hearts, Runnable settleLoss) {
        if (view.stage() == Siege.Stage.DEFEAT) {
            hearts.run();
            settleLoss.run();
            syncMode.run();
            return;
        }
        // Fallen defenders enter spectator mode after the cursor has been secured.
        if (view.stage() != Siege.Stage.BATTLE || view.admission(id) == Siege.Admission.WAITING) syncMode.run();
        // Restoring survival mode can grant first admission during this announcement.
        hearts.run();
    }

    static void onClone(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        data.repairs.cancel(data, player.getUUID());
        CoreStorage.forget(data, player.getUUID());
        if (event.isWasDeath()) SiegeData.forgetCreditedHearts(player.getPersistentData());
        applyHearts(player, event.isWasDeath() ? player : event.getOriginal(), data.siege());
    }

    static void applyHearts(ServerPlayer player, Player source, Siege siege) {
        var attribute = player.getAttribute(Attributes.MAX_HEALTH);
        var original = source.getAttribute(Attributes.MAX_HEALTH);
        if (attribute == null || original == null) return;
        var previous = original.getModifier(HEARTS);
        double was = previous == null ? 0 : previous.amount();
        var equipped = attribute.getModifier(HEARTS);
        double currentExtra = equipped == null ? 0 : equipped.amount();
        var change = SiegeData.applyHearts(siege, player.getUUID(), player.getPersistentData(),
                source.getHealth(), was, currentExtra, player.isAlive());
        change.ifPresent(next -> {
            if (next.extra() == 0) {
                attribute.removeModifier(HEARTS);
            } else {
                attribute.addOrReplacePermanentModifier(
                        new AttributeModifier(HEARTS, next.extra(), AttributeModifier.Operation.ADD_VALUE));
            }
            player.setHealth((float) next.health());
        });
    }
}
