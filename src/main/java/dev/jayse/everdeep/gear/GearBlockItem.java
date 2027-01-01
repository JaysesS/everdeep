package dev.jayse.everdeep.gear;

import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

abstract class GearBlockItem extends BlockItem implements GearItem {
    GearBlockItem(Block block, Properties properties) {
        super(block, properties.stacksTo(1));
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        return place(context.getLevel().isClientSide(), () -> super.place(context), () -> {
            // BlockItem already broadcasts the sound to everyone except the installer.
            if (context.getPlayer() instanceof ServerPlayer player) {
                var sound = getBlock().defaultBlockState().getSoundType(context.getLevel(), context.getClickedPos(), player);
                player.playNotifySound(sound.getPlaceSound(), SoundSource.BLOCKS,
                        (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8f);
            }
        });
    }

    static InteractionResult place(boolean client, Supplier<InteractionResult> install, Runnable sound) {
        // A rejected placement does not resend an unchanged server inventory slot.
        if (client) return InteractionResult.SUCCESS;
        var result = install.get();
        if (result.consumesAction()) sound.run();
        return result;
    }
}
