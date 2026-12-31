package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.server.SiegeData;
import dev.jayse.everdeep.server.SiegePause;
import dev.jayse.everdeep.server.SiegePlayers;
import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class AutoDrillItem extends BlockItem implements GearItem {
    public AutoDrillItem(Block block, Properties properties) {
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

    @Override
    protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        var world = SiegePlayers.dimension(context.getLevel());
        if (!(context.getPlayer() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || SiegePause.restricted(player)) return false;
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            SiegePlayers.unsupported(player);
            return false;
        }
        var cell = SiegeData.cell(context.getClickedPos());
        var rarity = GearItem.rarity(context.getItemInHand());
        boolean placed = data.siege().installDrill(world, cell, rarity, () -> super.placeBlock(context, state));
        if (placed) data.setDirty();
        else if (world != Siege.Dimension.MINING) {
            player.sendSystemMessage(Component.translatable("everdeep.auto_drill.mine_only"));
        }
        return placed;
    }

    public static Component speed(AutoDrill.State state) {
        return Component.translatable("everdeep.auto_drill.speed", state.side(), state.side(), state.seconds());
    }

    public static Component status(AutoDrill.State state) {
        int unit = AutoDrill.BLOCKS_PER_COAL;
        return Component.translatable("everdeep.auto_drill.status", state.depth(), state.fuel() / unit,
                state.fuel() % unit, unit);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var rarity = GearItem.rarity(stack);
        lines.add(GearItem.rarityName(rarity));
        lines.add(speed(AutoDrill.State.empty(rarity)));
        lines.add(Component.translatable("everdeep.auto_drill.use"));
        GearItem.upgradeHint(rarity, lines);
    }
}
