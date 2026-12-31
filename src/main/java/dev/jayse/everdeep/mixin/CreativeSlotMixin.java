package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.gear.ArtifactTransfers;
import dev.jayse.everdeep.gear.CreativeInventory;
import dev.jayse.everdeep.siege.CreativeTransfer;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class CreativeSlotMixin implements CreativeInventory.Connection {
    @Shadow public ServerPlayer player;
    @Shadow private int dropSpamTickCount;
    @Unique private final CreativeTransfer everdeep$transfers = Siege.creativeTransfers();

    @Override public CreativeTransfer everdeep$transfers() { return everdeep$transfers; }
    @Override public boolean everdeep$canDrop() { return dropSpamTickCount < 200; }

    @Inject(method = "handleSetCreativeModeSlot", cancellable = true, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/Slot;setByPlayer(Lnet/minecraft/world/item/ItemStack;)V"))
    private void everdeep$creativeSlot(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo callback) {
        if (!ArtifactTransfers.creative(player, packet.slotNum(), packet.itemStack())) callback.cancel();
    }
}
