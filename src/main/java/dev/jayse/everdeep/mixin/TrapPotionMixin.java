package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.TrapDamage;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ThrownPotion.class)
abstract class TrapPotionMixin {
    @ModifyArg(method = "makeAreaOfEffectCloud", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"), index = 0)
    private Entity everdeep$rememberThrower(Entity cloud) {
        TrapDamage.spill((ThrownPotion) (Object) this, cloud);
        return cloud;
    }
}
