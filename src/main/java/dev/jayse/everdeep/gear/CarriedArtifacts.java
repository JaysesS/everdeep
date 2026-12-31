package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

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
        return BagItem.contents(bag).nonEmptyItems();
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

    public static void onDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getSource().is(DamageTypeTags.IS_FALL)) return;
        var worn = Siege.artifacts(new CarriedArtifacts(player.getInventory()));
        event.setNewDamage(worn.damage(Artifacts.Harm.FALL, event.getNewDamage()));
    }
}
