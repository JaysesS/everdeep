package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.SiegePlayers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
abstract class GameModeMixin {
    @Shadow @Final protected ServerPlayer player;

    // NeoForge's cancellable event still sees the previous mode.
    @Inject(method = "changeGameModeForPlayer", at = @At("RETURN"))
    private void everdeep$admitAfterChange(GameType mode, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ()) SiegePlayers.modeChanged(player);
    }
}
