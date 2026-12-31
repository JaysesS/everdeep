package dev.jayse.everdeep.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.jayse.everdeep.client.PickaxeEfficiency;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
abstract class PickaxeEfficiencyMixin {
    @ModifyExpressionValue(method = "getDigSpeed", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/entity/player/Player;getAttributeValue(Lnet/minecraft/core/Holder;)D"))
    private double everdeep$selectedEfficiency(double current) {
        return PickaxeEfficiency.forSelectedTool((Player) (Object) this, current);
    }
}
