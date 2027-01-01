package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.gear.CarriedArtifacts;
import dev.jayse.everdeep.gear.HandDrillItem;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class ToolDurability {
    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        var player = event.getEntity();
        if (player == null || !player.level().isClientSide) return;
        var stack = event.getItemStack();
        if (stack.getItem() instanceof HandDrillItem || !stack.isDamageableItem()
                || !stack.is(ItemTags.MINING_ENCHANTABLE)) return;
        if (Siege.artifacts(new CarriedArtifacts(player.getInventory())).protectsTools()) {
            append(event.getToolTip(), stack.getMaxDamage(), stack.getDamageValue(), event.getFlags().isAdvanced());
        }
    }

    static void append(List<Component> lines, int maximum, int damage, boolean advanced) {
        if (advanced && damage > 0) return; // Vanilla already shows damaged items in this mode.
        lines.add(Component.translatable("item.durability", maximum - damage, maximum));
    }
}
