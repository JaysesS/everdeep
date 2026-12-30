package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.jayse.everdeep.server.SiegePause;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class PausedPlayerMixin {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;
    @Shadow private boolean clientVehicleIsFloating;
    @Shadow private Vec3 awaitingPositionFromClient;

    // Keep the connection and acknowledgements alive, including the command to resume.
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;doTick()V"))
    private void everdeep$holdPlayer(ServerPlayer player, Operation<Void> tick) {
        if (!SiegePause.restricted(player)) {
            tick.call(player);
            return;
        }
        clientIsFloating = false;
        clientVehicleIsFloating = false;
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
    private void everdeep$stay(ServerboundMovePlayerPacket move, CallbackInfo callback) {
        if (!SiegePause.movementLocked(player)) return;
        callback.cancel();
        if (awaitingPositionFromClient != null) return;
        var pos = player.position();
        float yaw = move.getYRot(player.getYRot());
        float pitch = move.getXRot(player.getXRot());
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return;
        if (move.getX(pos.x) != pos.x || move.getY(pos.y) != pos.y || move.getZ(pos.z) != pos.z) {
            player.connection.teleport(pos.x, pos.y, pos.z, yaw, pitch);
        } else {
            player.setYRot(yaw);
            player.setXRot(pitch);
        }
    }

    @Inject(method = "handleMoveVehicle", at = @At("HEAD"), cancellable = true)
    private void everdeep$stayMounted(CallbackInfo callback) {
        if (!SiegePause.restricted(player)) return;
        callback.cancel();
        if (player.isPassenger()) player.connection.send(new ClientboundMoveVehiclePacket(player.getRootVehicle()));
    }

    // Acknowledge client predictions so local blocks and stacks revert to the server state.
    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void everdeep$noDigging(ServerboundPlayerActionPacket packet, CallbackInfo callback) {
        if (SiegePause.restricted(player)) everdeep$reject(packet.getSequence(), callback);
    }

    @Inject(method = "handleUseItemOn", at = @At("HEAD"), cancellable = true)
    private void everdeep$noPlacing(ServerboundUseItemOnPacket packet, CallbackInfo callback) {
        if (SiegePause.restricted(player)) everdeep$reject(packet.getSequence(), callback);
    }

    @Inject(method = "handleUseItem", at = @At("HEAD"), cancellable = true)
    private void everdeep$noItems(ServerboundUseItemPacket packet, CallbackInfo callback) {
        if (SiegePause.restricted(player)) everdeep$reject(packet.getSequence(), callback);
    }

    private void everdeep$reject(int sequence, CallbackInfo callback) {
        player.connection.ackBlockChangesUpTo(sequence);
        player.containerMenu.sendAllDataToRemote();
        callback.cancel();
    }

    @Inject(method = "handleSetCarriedItem", at = @At("HEAD"), cancellable = true)
    private void everdeep$holdSlot(CallbackInfo callback) {
        if (!SiegePause.restricted(player)) return;
        player.connection.send(new ClientboundSetCarriedItemPacket(player.getInventory().selected));
        callback.cancel();
    }

    @Inject(method = "handleContainerClose", at = @At("HEAD"), cancellable = true)
    private void everdeep$holdCursor(CallbackInfo callback) {
        if (SiegePause.active(player.server)) {
            SiegePause.deferClose(player);
            callback.cancel();
        }
    }

    @Inject(method = {"handleInteract", "handlePickItem", "handleContainerClick", "handlePlaceRecipe",
            "handleContainerButtonClick", "handleContainerSlotStateChanged", "handleSetCreativeModeSlot",
            "handleSelectTrade", "handleRenameItem", "handleSetBeaconPacket", "signBook", "updateBookContents"},
            at = @At("HEAD"), cancellable = true)
    private void everdeep$noTransfers(CallbackInfo callback) {
        if (!SiegePause.restricted(player)) return;
        player.containerMenu.sendAllDataToRemote();
        callback.cancel();
    }

    @Inject(method = "handleTeleportToEntityPacket", at = @At("HEAD"), cancellable = true)
    private void everdeep$watch(CallbackInfo callback) {
        if (SiegePause.movementLocked(player)) callback.cancel();
    }

    @Inject(method = {"handlePlayerInput", "handlePaddleBoat", "handlePlayerAbilities", "handlePlayerCommand",
            "handleSetCommandBlock", "handleSetCommandMinecart",
            "handleSetStructureBlock", "handleSetJigsawBlock", "handleJigsawGenerate", "updateSignText",
            "handleChangeDifficulty", "handleLockDifficulty"}, at = @At("HEAD"), cancellable = true)
    private void everdeep$noWorldChanges(CallbackInfo callback) {
        if (SiegePause.restricted(player)) callback.cancel();
    }
}
