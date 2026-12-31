package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.jayse.everdeep.client.CreativeArtifacts;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(AbstractContainerMenu.class)
abstract class CreativeMoveMixin {
    @WrapMethod(method = "clicked")
    private void everdeep$moveCreative(int slot, int button, ClickType type, Player player, Operation<Void> click) {
        if (player.level().isClientSide && (type == ClickType.SWAP || type == ClickType.QUICK_MOVE)) {
            CreativeArtifacts.move(player, () -> click.call(slot, button, type, player));
        } else {
            click.call(slot, button, type, player);
        }
    }
}
