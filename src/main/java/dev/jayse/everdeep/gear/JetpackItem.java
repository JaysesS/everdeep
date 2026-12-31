package dev.jayse.everdeep.gear;

import com.mojang.serialization.Codec;
import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Jetpack;
import java.math.BigDecimal;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public class JetpackItem extends Item implements Equipable, GearItem {
    public static final Codec<Integer> SPENT = Codec.intRange(0, new Jetpack(GearRarity.LEGENDARY, 0).capacity());
    public static final Codec<Boolean> HALF_TICK = Codec.BOOL;

    public JetpackItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    public static boolean airborne(Player player) {
        return !player.onGround() && !player.isInLiquid() && !player.isFallFlying();
    }

    @Override public EquipmentSlot getEquipmentSlot() { return EquipmentSlot.CHEST; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return swapWithEquipmentSlot(this, level, player, hand);
    }

    public static Jetpack read(ItemStack stack) {
        return new Jetpack(GearItem.rarity(stack), stack.getOrDefault(Everdeep.JETPACK_SPENT.get(), 0),
                stack.getOrDefault(Everdeep.JETPACK_HALF_TICK.get(), false));
    }

    public static void save(ItemStack stack, Jetpack pack) {
        if (pack.spent() == 0) stack.remove(Everdeep.JETPACK_SPENT.get());
        else stack.set(Everdeep.JETPACK_SPENT.get(), pack.spent());
        if (pack.halfTick()) stack.set(Everdeep.JETPACK_HALF_TICK.get(), true);
        else stack.remove(Everdeep.JETPACK_HALF_TICK.get());
    }

    public static Component time(Jetpack pack) {
        var seconds = BigDecimal.valueOf(pack.remaining() * 5L, 2).stripTrailingZeros().toPlainString();
        return Component.translatable("everdeep.jetpack.time", seconds);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var pack = read(stack);
        lines.add(GearItem.rarityName(pack.rarity()));
        lines.add(time(pack));
        lines.add(Component.translatable("everdeep.jetpack.speed", pack.speed()));
        lines.add(Component.translatable("everdeep.jetpack.use"));
        GearItem.upgradeHint(pack.rarity(), lines);
    }
}
