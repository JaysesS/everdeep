package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.jayse.everdeep.gear.ArtifactTransfers;
import java.util.ArrayList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(RecipeBookMenu.class)
abstract class RecipeInputsMixin {
    @WrapMethod(method = "handlePlacement")
    private void everdeep$returnGrid(boolean all, RecipeHolder<?> recipe, ServerPlayer player, Operation<Void> place) {
        var menu = (RecipeBookMenu<?, ?>) (Object) this;
        var inputs = new ArrayList<ItemStack>();
        for (int i = 0; i < menu.getSize(); i++) {
            if (menu.shouldMoveToInventory(i)) inputs.add(menu.getSlot(i).getItem());
        }
        ArtifactTransfers.returnInputs(player.getInventory(), inputs, () -> place.call(all, recipe, player));
    }
}
