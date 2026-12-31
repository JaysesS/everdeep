package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.gear.WindRing;
import dev.jayse.everdeep.network.JetpackPackets;
import dev.jayse.everdeep.server.JetpackFlight;
import dev.jayse.everdeep.server.JetpackPilot;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class JetpackMixin implements JetpackFlight.Controls {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;
    @Shadow private Vec3 awaitingPositionFromClient;
    @Unique private final JetpackFlight<ItemStack> everdeep$flight = new JetpackFlight<>();

    @Override public void everdeep$jetpackInput(boolean held) {
        everdeep$flight.input(new JetpackPilot(player), held && awaitingPositionFromClient == null);
    }

    @Override public void everdeep$jetpackReceipt(JetpackPackets.Receipt receipt) {
        everdeep$flight.received(receipt);
    }

    // Before resetPosition records the coordinates restored after ServerPlayer.doTick.
    @Inject(method = "tick", at = @At("HEAD"))
    private void everdeep$lift(CallbackInfo callback) {
        everdeep$flight.tick(new JetpackPilot(player), awaitingPositionFromClient != null);
        if (everdeep$flight.lifting()) clientIsFloating = false;
    }

    // The jetpack moves the player without setting creative flight or elytra flags.
    @Inject(method = "tick", at = @At("TAIL"))
    private void everdeep$updateWindRing(CallbackInfo callback) {
        WindRing.onTick(player, everdeep$flight.lifting());
    }

    // Vanilla has validated all coordinates and switched to the server thread.
    @ModifyVariable(method = "handleMovePlayer", argsOnly = true, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;updateAwaitingTeleport()Z"))
    private ServerboundMovePlayerPacket everdeep$movement(ServerboundMovePlayerPacket move) {
        return everdeep$flight.movement(move, player.getY());
    }

    @Inject(method = "teleport(DDDFFLjava/util/Set;)V", at = @At("HEAD"))
    private void everdeep$stopAtTeleport(CallbackInfo callback) {
        everdeep$flight.cancel();
    }
}
