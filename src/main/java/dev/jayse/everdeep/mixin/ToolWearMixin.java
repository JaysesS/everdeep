package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.jayse.everdeep.gear.CarriedArtifacts;
import dev.jayse.everdeep.siege.Siege;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemStack.class)
abstract class ToolWearMixin {
    // All tool uses, including each successful drill block, reach this point after Unbreaking.
    @ModifyExpressionValue(method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;processDurabilityChange(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;I)I"))
    private int everdeep$toolWear(int wear, int initial, ServerLevel level, LivingEntity owner, Consumer<Item> broken) {
        if (wear <= 0 || !(owner instanceof ServerPlayer player)) return wear;
        if (!((ItemStack) (Object) this).is(ItemTags.MINING_ENCHANTABLE)) return wear;
        var worn = Siege.artifacts(new CarriedArtifacts(player.getInventory()));
        return worn.toolWear(wear, ThreadLocalRandom.current()::nextInt);
    }
}
