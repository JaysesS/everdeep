package dev.jayse.everdeep.gear;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.GearRarity;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public abstract class GearItem extends Item {
    public static final Codec<GearRarity> RARITY = Codec.STRING.comapFlatMap(id -> {
        for (var rarity : GearRarity.values()) {
            if (rarity.id().equals(id)) return DataResult.success(rarity);
        }
        return DataResult.error(() -> "Unknown gear rarity " + id);
    }, GearRarity::id);

    protected GearItem(Properties properties) { super(properties); }

    protected static GearRarity rarity(ItemStack stack) {
        return stack.getOrDefault(Everdeep.GEAR_RARITY.get(), GearRarity.COMMON);
    }

    protected void setRarity(ItemStack stack, GearRarity rarity) {
        stack.set(Everdeep.GEAR_RARITY.get(), rarity);
    }

    public static Component rarityName(GearRarity rarity) {
        int color = switch (rarity) {
            case COMMON -> 0xffffff;
            case UNCOMMON -> 0x55ff55;
            case RARE -> 0x5599ff;
            case EPIC -> 0xd580ff;
            case LEGENDARY -> 0xff982e;
        };
        return Component.translatable("everdeep.rarity." + rarity.id()).withColor(color);
    }

    protected static void upgradeHint(GearRarity rarity, List<Component> lines) {
        rarity.upgradeMaterial().ifPresent(id -> lines.add(Component.translatable("everdeep.bag.upgrade",
                BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDescription())));
    }
}
