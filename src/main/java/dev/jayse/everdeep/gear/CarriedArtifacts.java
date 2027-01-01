package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.MiningRings;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

public record CarriedArtifacts(Inventory inventory) implements Artifacts.Inventory<ItemStack> {
    // The selected hand is already in the hotbar. Count the cursor while moving items.
    @Override public int slots() { return inventory.getContainerSize() + 1; }
    @Override public ItemStack item(int slot) {
        return slot == inventory.getContainerSize() ? inventory.player.containerMenu.getCarried() : inventory.getItem(slot);
    }

    @Override public boolean isBag(ItemStack stack) { return stack.getItem() instanceof BagItem; }
    @Override public boolean canOpen(ItemStack stack) {
        return new CarriedBags(inventory).bag(stack) != null;
    }

    @Override public boolean canPack(ItemStack bag, ItemStack item) {
        return BagItem.read(bag).accepts(BagItem.cargo(item));
    }
    @Override public boolean otherStorage(ItemStack stack) {
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        return bundle != null && !bundle.isEmpty() || !isBag(stack) && BagItem.contents(stack).getSlots() > 0;
    }

    @Override public Iterable<ItemStack> accessibleContents(ItemStack bag) {
        var stored = BagItem.contents(bag).nonEmptyItems();
        if (inventory.player.containerMenu instanceof BagMenu menu && menu.session() == null) {
            return menu.visibleContents(inventory, bag, stored);
        }
        return stored;
    }

    @Override public Iterable<ItemStack> contents(ItemStack stack) {
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        var contents = BagItem.contents(stack);
        if (bundle == null || bundle.isEmpty()) return contents.nonEmptyItems();
        return java.util.stream.Stream.concat(contents.nonEmptyStream(), bundle.itemCopyStream()).toList();
    }
    @Override public int count(ItemStack stack) { return stack.getCount(); }
    @Override public boolean sameItem(ItemStack left, ItemStack right) {
        return ItemStack.isSameItemSameComponents(left, right);
    }
    @Override public Artifacts.Kind artifact(ItemStack stack) {
        return stack.getItem() instanceof ArtifactItem item ? item.kind() : null;
    }
    @Override public GearRarity rarity(ItemStack stack) { return GearItem.rarity(stack); }

    public static void accelerate(PlayerEvent.BreakSpeed event, MiningRings.Bonus bonus) {
        if (bonus.percent() == 0) return;
        var tool = event.getEntity().getMainHandItem();
        if (tool.is(ItemTags.PICKAXES) || tool.getItem() instanceof HandDrillItem) {
            event.setNewSpeed(bonus.speed(event.getNewSpeed()));
        }
    }

    public static void onDamage(LivingDamageEvent.Pre event) {
        if (event.getEntity() instanceof ServerPlayer player) protect(new CarriedArtifacts(player.getInventory()), event);
    }

    static void protect(Artifacts.Inventory<?> inventory, LivingDamageEvent.Pre event) {
        var source = harm(event.getSource());
        if (source == Artifacts.Harm.OTHER) return;
        event.setNewDamage(Siege.artifacts(inventory).damage(source, event.getNewDamage()));
    }

    private static Artifacts.Harm harm(DamageSource source) {
        if (source.is(DamageTypeTags.IS_FALL)) return Artifacts.Harm.FALL;
        if (source.is(DamageTypes.ARROW)) return Artifacts.Harm.ARROW;
        if (source.is(DamageTypes.LAVA)) return Artifacts.Harm.LAVA;
        if (source.is(DamageTypeTags.IS_FIRE)) return Artifacts.Harm.FIRE;
        return Artifacts.Harm.OTHER;
    }
}
