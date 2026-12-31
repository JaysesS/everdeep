package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.WaveRecovery;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class WaveRemovalMixin implements WaveRecovery.Registered {
    @Shadow private EntityInLevelCallback levelCallback;

    @Override
    public boolean everdeep$registered() {
        return levelCallback != EntityInLevelCallback.NULL;
    }

    // Tracking can stop before removal or resume without another join event.
    @Inject(method = "setRemoved", at = @At("HEAD"))
    private void everdeep$rememberEnemy(Entity.RemovalReason reason, CallbackInfo callback) {
        if (reason.shouldDestroy() || reason == Entity.RemovalReason.UNLOADED_TO_CHUNK) {
            WaveRecovery.beforeRemoval((Entity) (Object) this, reason);
        }
    }
}
