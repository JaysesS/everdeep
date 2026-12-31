package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.GearRarity;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public final class ArtifactItem extends Item implements GearItem {
    private final Artifacts.Kind kind;

    public ArtifactItem(Properties properties, Artifacts.Kind kind) {
        super(properties.stacksTo(1));
        this.kind = kind;
    }

    Artifacts.Kind kind() { return kind; }

    @Override public boolean canFitInsideContainerItems(ItemStack stack) {
        return false;
    }

    static Component effect(Artifacts.Kind kind, GearRarity rarity) {
        return Component.translatable("everdeep.artifact." + kind.path(), kind.bonus(rarity));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var rarity = GearItem.rarity(stack);
        lines.add(GearItem.rarityName(rarity));
        lines.add(effect(kind, rarity));
        if (kind == Artifacts.Kind.PROSPECTOR_RING) lines.add(Component.translatable("everdeep.artifact.series"));
        lines.add(Component.translatable("everdeep.artifact.limit"));
        GearItem.upgradeHint(rarity, lines);
    }
}
