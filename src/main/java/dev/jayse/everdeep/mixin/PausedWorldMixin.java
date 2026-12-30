package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.SiegePause;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class PausedWorldMixin {
    // Vanilla freeze still ticks players, their vehicles and the vehicles' passengers.
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void everdeep$holdRiders(Entity entity, CallbackInfo callback) {
        var level = (ServerLevel) (Object) this;
        if (!level.tickRateManager().runsNormally() && SiegePause.active(level.getServer())) callback.cancel();
    }
}
