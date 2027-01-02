package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.server.RecipeAccess;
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

public final class GearUpgrade extends CustomRecipe implements GearRarity.Crafting<ItemStack> {
    public GearUpgrade(CraftingBookCategory category) {
        super(category);
    }

    private ItemStack result(CraftingInput input) {
        if (input.ingredientCount() != 2) return ItemStack.EMPTY;
        var items = input.items().stream().filter(stack -> !stack.isEmpty()).toList();
        return Siege.upgradeGear(items, this).orElse(ItemStack.EMPTY);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        var output = result(input);
        return !output.isEmpty() && RecipeAccess.allows(level, output);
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
    public GearRarity rarity(ItemStack stack) {
        return stack.getItem() instanceof GearItem ? GearItem.rarity(stack) : null;
    }

    @Override
    public String id(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }

    @Override
    public ItemStack copy(ItemStack stack) { return stack.copyWithCount(1); }

    @Override
    public void setRarity(ItemStack stack, GearRarity rarity) {
        ((GearItem) stack.getItem()).setRarity(stack, rarity);
    }
}
