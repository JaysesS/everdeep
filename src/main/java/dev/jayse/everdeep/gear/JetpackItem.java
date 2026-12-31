package dev.jayse.everdeep.gear;

import com.mojang.serialization.Codec;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Jetpack;
import java.math.BigDecimal;
import java.util.List;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentType;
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
import net.neoforged.neoforge.common.MutableDataComponentHolder;

public class JetpackItem extends Item implements Equipable, GearItem {
    public static final DataComponentType<Integer> SPENT = DataComponentType.<Integer>builder()
            .persistent(Codec.intRange(0, new Jetpack(GearRarity.LEGENDARY, 0).capacity())).build();
    public static final DataComponentType<Boolean> HALF_TICK = DataComponentType.<Boolean>builder()
            .persistent(Codec.BOOL).build();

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
        return read(stack, GearItem.rarity(stack));
    }

    static Jetpack read(DataComponentHolder stack, GearRarity rarity) {
        return new Jetpack(rarity, stack.getOrDefault(SPENT, 0), stack.getOrDefault(HALF_TICK, false));
    }

    public static void save(MutableDataComponentHolder stack, Jetpack pack) {
        if (pack.spent() == 0) stack.remove(SPENT);
        else stack.set(SPENT, pack.spent());
        if (pack.halfTick()) stack.set(HALF_TICK, true);
        else stack.remove(HALF_TICK);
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
