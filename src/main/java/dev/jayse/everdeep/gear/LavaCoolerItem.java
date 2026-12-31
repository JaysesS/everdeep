package dev.jayse.everdeep.gear;

import com.mojang.serialization.Codec;
import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.server.LavaCooling;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.LavaCooler;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;

public final class LavaCoolerItem extends Item implements GearItem {
    public static final Codec<Integer> USES = Codec.intRange(0, new LavaCooler(GearRarity.LEGENDARY, 0).capacity());

    public LavaCoolerItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    private static LavaCooler read(ItemStack stack) {
        return new LavaCooler(GearItem.rarity(stack), stack.getOrDefault(Everdeep.COOLER_USES.get(), 0));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        var hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.ANY);
        if (hit.getType() != HitResult.Type.BLOCK || !level.getBlockState(hit.getBlockPos()).is(Blocks.LAVA)) {
            return InteractionResultHolder.pass(stack);
        }
        if (level.isClientSide()) return InteractionResultHolder.success(stack);
        if (!(player instanceof ServerPlayer owner)) return InteractionResultHolder.fail(stack);
        var before = read(stack);
        var after = LavaCooling.apply(owner, hand, stack, hit, before);
        if (before.equals(after)) {
            if (before.remaining() == 0) owner.sendSystemMessage(remaining(before));
            return InteractionResultHolder.fail(stack);
        }
        BagPickup.giveAndSync(owner, () -> {
            stack.set(Everdeep.COOLER_USES.get(), after.spent());
            return true;
        });
        owner.sendSystemMessage(remaining(after));
        return InteractionResultHolder.consume(stack);
    }

    static Component remaining(LavaCooler cooler) {
        return Component.translatable("everdeep.lava_cooler.remaining", cooler.remaining(), cooler.capacity());
    }

    static int barWidth(LavaCooler cooler) {
        return Math.ceilDiv(13 * cooler.remaining(), cooler.capacity());
    }

    @Override public int getBarWidth(ItemStack stack) { return barWidth(read(stack)); }
    @Override public int getBarColor(ItemStack stack) { return 0x4aaca0; }
    @Override public boolean isBarVisible(ItemStack stack) { return true; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var cooler = read(stack);
        lines.add(GearItem.rarityName(cooler.rarity()));
        lines.add(remaining(cooler));
        lines.add(Component.translatable("everdeep.lava_cooler.use"));
        GearItem.upgradeHint(cooler.rarity(), lines);
    }
}
