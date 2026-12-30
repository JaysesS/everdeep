package dev.jayse.everdeep.worlds;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Collections;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExpeditionResourcesTest {
    private JsonObject data(String path) throws IOException {
        try (var input = getClass().getResourceAsStream("/data/everdeep/" + path + ".json")) {
            assertNotNull(input, path);
            return JsonParser.parseReader(new InputStreamReader(input)).getAsJsonObject();
        }
    }

    @Test
    void aCopperIngotAndFourCobblestoneMakeOneGateBeforeTheFirstCore() throws IOException {
        var recipe = data("recipe/mining_gate");
        assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString());
        var items = StreamSupport.stream(recipe.getAsJsonArray("ingredients").spliterator(), false)
                .map(i -> i.getAsJsonObject().get("item").getAsString()).toList();
        assertEquals(5, items.size());
        assertEquals(4, Collections.frequency(items, "minecraft:cobblestone"));
        assertEquals(1, Collections.frequency(items, "minecraft:copper_ingot"));
        assertEquals("everdeep:mining_gate", recipe.getAsJsonObject("result").get("id").getAsString());
        assertEquals(1, recipe.getAsJsonObject("result").get("count").getAsInt());
    }

    @Test
    void miningWorldUsesTheOrdinaryOverworldNoiseAndBiomeFeatures() throws IOException {
        var dimension = data("dimension/mining");
        assertEquals("minecraft:overworld", dimension.get("type").getAsString());
        var generator = dimension.getAsJsonObject("generator");
        assertEquals("minecraft:noise", generator.get("type").getAsString());
        assertEquals("minecraft:overworld", generator.get("settings").getAsString());
        var biomes = generator.getAsJsonObject("biome_source");
        assertEquals("minecraft:multi_noise", biomes.get("type").getAsString());
        assertEquals("minecraft:overworld", biomes.get("preset").getAsString());
    }
}
