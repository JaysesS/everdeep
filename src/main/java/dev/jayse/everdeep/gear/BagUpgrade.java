package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

public final class BagUpgrade extends CustomRecipe implements Bag.Crafting<ItemStack> {
    public BagUpgrade(CraftingBookCategory category) {
        super(category);
    }

    private ItemStack result(CraftingInput input) {
        if (input.ingredientCount() != 2) return ItemStack.EMPTY;
        var items = input.items().stream().filter(stack -> !stack.isEmpty()).toList();
        return Siege.upgradeBag(items, this).orElse(ItemStack.EMPTY);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !result(input).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return result(input);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return Everdeep.BAG_UPGRADE.get();
    }

    @Override
    public Bag bag(ItemStack stack) { return BagItem.read(stack); }

    @Override
    public String id(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }

    @Override
    public ItemStack copy(ItemStack stack) { return stack.copyWithCount(1); }

    @Override
    public void setRarity(ItemStack stack, GearRarity rarity) {
        stack.set(Everdeep.GEAR_RARITY.get(), rarity);
    }
}
