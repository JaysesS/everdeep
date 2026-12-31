package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;

public final class BagItem extends Item implements GearItem {
    private final Bag.Kind kind;

    public BagItem(Properties properties, Bag.Kind kind) {
        super(properties.stacksTo(1));
        this.kind = kind;
    }

    static Bag read(ItemStack stack) {
        if (!(stack.getItem() instanceof BagItem item)) return null;
        return new Bag(item.kind, GearItem.rarity(stack));
    }

    static ItemContainerContents contents(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
    }

    static Bag.Cargo cargo(ItemStack stack) {
        boolean storage = stack.getItem() instanceof BagItem || stack.has(DataComponents.BUNDLE_CONTENTS)
                || stack.getCapability(Capabilities.ItemHandler.ITEM) != null;
        return cargo(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.canFitInsideContainerItems(),
                contents(stack).getSlots(), storage,
                tag -> stack.is(TagKey.create(Registries.ITEM, ResourceLocation.parse(tag))));
    }

    static Bag.Cargo cargo(String id, boolean fits, int occupiedSlots, boolean storage, Predicate<String> tagged) {
        // Artifacts opt out of vanilla portable storage. Both Everdeep bags still accept them.
        return Bag.Cargo.of(id, occupiedSlots > 0 || storage || !fits && !tagged.test("everdeep:artifacts"), tagged);
    }

    @Override
    public boolean canFitInsideContainerItems(ItemStack stack) {
        return false;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!player.isAlive() || player.isSpectator()) return InteractionResultHolder.fail(stack);
        if (!level.isClientSide) {
            var held = hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : Inventory.SLOT_OFFHAND;
            var session = Siege.openBag(new CarriedBags(player.getInventory()), held).orElse(null);
            if (session == null) return InteractionResultHolder.fail(stack);
            var provider = new SimpleMenuProvider((id, inventory, owner) ->
                    new BagMenu(id, inventory, session.open(), session), stack.getHoverName());
            player.openMenu(provider, buffer -> BagMenu.OPEN.encode(buffer, session.open()));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var bag = read(stack);
        var contents = contents(stack);
        lines.add(GearItem.rarityName(bag.rarity()));
        lines.add(Component.translatable("everdeep.bag.fill", contents.nonEmptyStream().count(), bag.slots()));
        if (kind == Bag.Kind.MINERS_BAG) lines.add(Component.translatable("everdeep.bag.minerals"));
        lines.add(Component.translatable("everdeep.bag.no_storage"));
        GearItem.upgradeHint(bag.rarity(), lines);
    }
}
