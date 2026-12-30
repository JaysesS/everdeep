package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.BaseConstruction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Level.class)
abstract class LevelMixin {
    @Inject(method = "setBlockEntity", at = @At("TAIL"))
    private void everdeep$piston(BlockEntity entity, CallbackInfo callback) {
        BaseConstruction.piston((Level) (Object) this, entity);
    }
}
