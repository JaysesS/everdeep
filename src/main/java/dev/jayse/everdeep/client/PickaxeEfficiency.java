package dev.jayse.everdeep.client;

import dev.jayse.everdeep.gear.CarriedArtifacts;
import dev.jayse.everdeep.siege.Siege;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

public final class PickaxeEfficiency {
    static final ResourceLocation EFFICIENCY = ResourceLocation.withDefaultNamespace("enchantment.efficiency/mainhand");

    public static boolean wearingRing(Player player) {
        return Siege.artifacts(new CarriedArtifacts(player.getInventory())).hasMiningRing();
    }

    public static double forSelectedTool(Player player, double current) {
        if (!player.level().isClientSide || player != Minecraft.getInstance().player) return current;
        var tool = player.getMainHandItem();
        if (!tool.is(ItemTags.PICKAXES)) return current;
        var received = player.getAttribute(Attributes.MINING_EFFICIENCY);
        if (received == null) return current;
        var previous = received.getModifier(EFFICIENCY);
        if (previous == null && !tool.isEnchanted()) return current;
        var selected = new AttributeModifier[1];
        tool.forEachModifier(EquipmentSlot.MAINHAND, (type, modifier) -> {
            if (type.equals(Attributes.MINING_EFFICIENCY) && modifier.id().equals(EFFICIENCY)) selected[0] = modifier;
        });
        if (Objects.equals(previous, selected[0]) || !wearingRing(player)) return current;
        var prediction = new AttributeInstance(received.getAttribute(), ignored -> {});
        predict(received, selected[0], prediction);
        return prediction.getValue();
    }

    // The slot has already changed locally, but the latest packet can still describe the old tool.
    static void predict(AttributeInstance received, AttributeModifier selected, AttributeInstance prediction) {
        prediction.replaceFrom(received);
        prediction.removeModifier(EFFICIENCY);
        if (selected != null) prediction.addTransientModifier(selected);
    }
}
