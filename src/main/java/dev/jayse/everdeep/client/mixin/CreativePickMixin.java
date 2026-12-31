package dev.jayse.everdeep.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.jayse.everdeep.client.CreativeArtifacts;
import dev.jayse.everdeep.siege.CreativeTransfer.Action;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Minecraft.class)
abstract class CreativePickMixin {
    @WrapMethod(method = "pickBlock")
    private void everdeep$pickBlock(Operation<Void> pick) {
        var client = (Minecraft) (Object) this;
        if (client.player != null && client.player.getAbilities().instabuild) {
            CreativeArtifacts.move(client, Action.PICK, () -> pick.call());
        } else pick.call();
    }
}
