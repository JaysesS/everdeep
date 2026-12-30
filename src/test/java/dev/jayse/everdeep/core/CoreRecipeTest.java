package dev.jayse.everdeep.core;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Collections;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoreRecipeTest {
    @Test
    void craftingTableMakesOneCoreFromFourIronFourCopperAndOneRedstone() throws IOException {
        try (var input = getClass().getResourceAsStream("/data/everdeep/recipe/base_core.json")) {
            assertNotNull(input);
            var recipe = JsonParser.parseReader(new InputStreamReader(input)).getAsJsonObject();
            assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString());
            var ingredients = StreamSupport.stream(recipe.getAsJsonArray("ingredients").spliterator(), false)
                    .map(i -> i.getAsJsonObject().get("item").getAsString()).toList();
            assertEquals(9, ingredients.size());
            assertEquals(4, Collections.frequency(ingredients, "minecraft:iron_ingot"));
            assertEquals(4, Collections.frequency(ingredients, "minecraft:copper_ingot"));
            assertEquals(1, Collections.frequency(ingredients, "minecraft:redstone"));
            var result = recipe.getAsJsonObject("result");
            assertEquals("everdeep:base_core", result.get("id").getAsString());
            assertEquals(1, result.get("count").getAsInt());
        }
    }
}
