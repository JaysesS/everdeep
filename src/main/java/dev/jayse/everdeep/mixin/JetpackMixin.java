package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.jayse.everdeep.server.JetpackFlight;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class JetpackMixin implements JetpackFlight.Controls {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;
    @Shadow private Vec3 awaitingPositionFromClient;
    @Unique private final JetpackFlight everdeep$flight = new JetpackFlight();

    @Override public void everdeep$jetpackInput(boolean held) {
        everdeep$flight.input(player, held && !everdeep$flight.transferring(awaitingPositionFromClient));
    }

    // Before resetPosition records the coordinates restored after ServerPlayer.doTick.
    @Inject(method = "tick", at = @At("HEAD"))
    private void everdeep$lift(CallbackInfo callback) {
        everdeep$flight.tick(player, everdeep$flight.transferring(awaitingPositionFromClient));
        if (everdeep$flight.lifting()) {
            clientIsFloating = false;
            awaitingPositionFromClient = everdeep$flight.pendingPosition(awaitingPositionFromClient, player.getY());
        }
    }

    // Leave the first read (finite coordinate validation) and horizontal movement intact.
    @ModifyExpressionValue(method = "handleMovePlayer", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getY(D)D"))
    private double everdeep$height(double reported) {
        return everdeep$flight.vertical(player.getY(), reported);
    }

    @ModifyExpressionValue(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;isOnGround()Z"))
    private boolean everdeep$airborne(boolean grounded) {
        return grounded && !everdeep$flight.lifting();
    }

    @Inject(method = "teleport(DDDFFLjava/util/Set;)V", at = @At("HEAD"))
    private void everdeep$stopAtTeleport(CallbackInfo callback) {
        everdeep$flight.cancel();
    }
}
