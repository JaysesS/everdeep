package dev.jayse.everdeep.gear;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.Tags;

public final class BagItem extends Item {
    public static final Codec<GearRarity> RARITY = Codec.STRING.comapFlatMap(id -> {
        for (var rarity : GearRarity.values()) {
            if (rarity.id().equals(id)) return DataResult.success(rarity);
        }
        return DataResult.error(() -> "Unknown gear rarity " + id);
    }, GearRarity::id);
    private static final TagKey<Item> ARTIFACTS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "artifacts"));
    private final Bag.Kind kind;

    public BagItem(Properties properties, Bag.Kind kind) {
        super(properties.stacksTo(1));
        this.kind = kind;
    }

    static Bag read(ItemStack stack) {
        if (!(stack.getItem() instanceof BagItem item)) return null;
        return new Bag(item.kind, stack.getOrDefault(Everdeep.GEAR_RARITY.get(), GearRarity.COMMON));
    }

    static ItemContainerContents contents(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
    }

    static Bag.Cargo cargo(ItemStack stack) {
        if (!stack.canFitInsideContainerItems() || stack.has(DataComponents.BUNDLE_CONTENTS)
                || contents(stack).getSlots() > 0 || stack.getCapability(Capabilities.ItemHandler.ITEM) != null) {
            return Bag.Cargo.STORAGE;
        }
        if (stack.is(ARTIFACTS)) return Bag.Cargo.ARTIFACT;
        if (stack.is(Items.REDSTONE)) return Bag.Cargo.OTHER;
        if (stack.is(Items.COAL) || stack.is(Tags.Items.RAW_MATERIALS) || stack.is(Tags.Items.GEMS)) {
            return Bag.Cargo.MINERAL;
        }
        return Bag.Cargo.OTHER;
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

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var bag = read(stack);
        var contents = contents(stack);
        lines.add(rarityName(bag.rarity()));
        lines.add(Component.translatable("everdeep.bag.fill", contents.nonEmptyStream().count(), bag.slots()));
        if (kind == Bag.Kind.MINERS_BAG) lines.add(Component.translatable("everdeep.bag.minerals"));
        lines.add(Component.translatable("everdeep.bag.no_storage"));
        bag.rarity().upgradeMaterial().ifPresent(id -> lines.add(Component.translatable("everdeep.bag.upgrade",
                BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDescription())));
    }
}
