package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.MissingEnemies;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class WaveRemovalMixin {
    // Tracking can stop before removal or resume without another join event.
    @Inject(method = "setRemoved", at = @At("HEAD"))
    private void everdeep$rememberEnemy(Entity.RemovalReason reason, CallbackInfo callback) {
        if (reason.shouldDestroy()) MissingEnemies.beforeRemoval((Entity) (Object) this, reason);
    }
}
