package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.server.HandDrilling;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.HandDrill;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class HandDrillItem extends Item implements GearItem {
    private static final HandDrill COMMON = new HandDrill(GearRarity.COMMON, 0);

    public HandDrillItem(Properties properties) {
        super(properties.durability(COMMON.durability()).component(DataComponents.TOOL, tool(COMMON)));
    }

    private static Tiers tier(HandDrill drill) {
        return drill.level() == HandDrill.Level.IRON ? Tiers.IRON : Tiers.DIAMOND;
    }

    private static Tool tool(HandDrill drill) {
        return tool(drill, BuiltInRegistries.BLOCK::getOrCreateTag);
    }

    static Tool tool(HandDrill drill, Function<TagKey<Block>, HolderSet<Block>> blocks) {
        var excluded = blocks.apply(tier(drill).getIncorrectBlocksForDrops());
        var mineable = blocks.apply(BlockTags.MINEABLE_WITH_PICKAXE);
        float speed = Tiers.IRON.getSpeed() * drill.speedMultiplier();
        // Vanilla calls mineBlock before removal. Charge only after verified removal.
        return new Tool(List.of(new Tool.Rule(excluded, Optional.empty(), Optional.of(false)),
                new Tool.Rule(mineable, Optional.of(speed), Optional.of(true))), 1, 0);
    }

    public static HandDrill read(ItemStack stack) {
        return new HandDrill(GearItem.rarity(stack), stack.getDamageValue());
    }

    @Override
    public void setRarity(ItemStack stack, GearRarity rarity) {
        GearItem.super.setRarity(stack, rarity);
        var drill = read(stack);
        stack.set(DataComponents.MAX_DAMAGE, drill.durability());
        stack.set(DataComponents.TOOL, tool(drill));
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        // Redstone ore consumes ordinary right clicks before Item.useOn.
        if (context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        var state = context.getLevel().getBlockState(context.getClickedPos());
        if (state.hasBlockEntity() || !state.is(BlockTags.MINEABLE_WITH_PICKAXE)) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer player) {
            HandDrilling.begin(player, context);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return player instanceof ServerPlayer server && HandDrilling.breaking(server, pos);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var drill = read(stack);
        lines.add(GearItem.rarityName(drill.rarity()));
        lines.add(Component.translatable("everdeep.hand_drill.use"));
        var speed = BigDecimal.valueOf(drill.speedMultiplier()).stripTrailingZeros().toPlainString();
        var tier = tier(drill) == Tiers.IRON ? "item.minecraft.iron_pickaxe" : "item.minecraft.diamond_pickaxe";
        lines.add(Component.translatable("everdeep.hand_drill.speed", speed, Component.translatable(tier)));
        lines.add(Component.translatable("everdeep.hand_drill.durability", drill.remaining(), drill.durability()));
        GearItem.upgradeHint(drill.rarity(), lines);
    }
}
