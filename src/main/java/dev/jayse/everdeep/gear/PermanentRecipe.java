package dev.jayse.everdeep.gear;

import com.mojang.serialization.MapCodec;
import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.server.RecipeAccess;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;

public record PermanentRecipe(ShapelessRecipe recipe) implements CraftingRecipe {
    @Override
    public boolean matches(CraftingInput input, Level level) {
        return recipe.matches(input, level) && RecipeAccess.allows(level, getResultItem(level.registryAccess()));
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return recipe.assemble(input, registries);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) { return recipe.canCraftInDimensions(width, height); }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) { return recipe.getResultItem(registries); }

    @Override
    public NonNullList<Ingredient> getIngredients() { return recipe.getIngredients(); }

    @Override
    public CraftingBookCategory category() { return recipe.category(); }

    @Override
    public String getGroup() { return recipe.getGroup(); }

    @Override
    public RecipeSerializer<?> getSerializer() { return Everdeep.PERMANENT_SHAPELESS.get(); }

    public static final class Serializer implements RecipeSerializer<PermanentRecipe> {
        @Override
        public MapCodec<PermanentRecipe> codec() {
            return SHAPELESS_RECIPE.codec().xmap(PermanentRecipe::new, PermanentRecipe::recipe);
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, PermanentRecipe> streamCodec() {
            return SHAPELESS_RECIPE.streamCodec().map(PermanentRecipe::new, PermanentRecipe::recipe);
        }
    }
}
