package dev.jayse.everdeep.gear;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.HandDrill;
import dev.jayse.everdeep.siege.Siege;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.Tiers;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HandDrillResourcesTest {
    @Test
    void allMiningSpeedsUseIronAsTheReferenceEvenWhenDiamondCanBeHarvested() {
        var speeds = List.of(6f, 7.5f, 9f, 10.5f, 12f);
        var levels = List.of(Tiers.IRON, Tiers.IRON, Tiers.DIAMOND, Tiers.DIAMOND, Tiers.DIAMOND);
        for (var rarity : GearRarity.values()) {
            var drill = new HandDrill(rarity, 10);
            assertEquals(speeds.get(rarity.ordinal()), HandDrillItem.speed(drill));
            assertEquals(levels.get(rarity.ordinal()), HandDrillItem.tier(drill));
        }
    }

    private JsonObject json(String path) throws IOException {
        try (var input = getClass().getResourceAsStream("/" + path + ".json")) {
            assertNotNull(input, path);
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void firstModelAnOrdinaryDrillCanBeCraftedFromTheStart() throws IOException {
        var grant = json("data/everdeep/advancement/recipes/hand_drill");
        var criteria = grant.getAsJsonObject("criteria");
        assertEquals(1, criteria.size());
        assertEquals("minecraft:tick", criteria.getAsJsonObject("join").get("trigger").getAsString());
        var recipes = grant.getAsJsonObject("rewards").getAsJsonArray("recipes");
        assertEquals(1, recipes.size());
        assertEquals("everdeep:hand_drill", recipes.get(0).getAsString());
        var recipe = json("data/everdeep/recipe/hand_drill");
        assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString());
        var items = new ArrayList<String>();
        recipe.getAsJsonArray("ingredients").forEach(i -> items.add(i.getAsJsonObject().get("item").getAsString()));
        assertEquals(7, items.size());
        assertEquals(3, Collections.frequency(items, "minecraft:iron_ingot"));
        assertEquals(2, Collections.frequency(items, "minecraft:copper_ingot"));
        assertTrue(items.contains("minecraft:stick"));
        assertTrue(items.contains("minecraft:redstone"));
        var result = recipe.getAsJsonObject("result");
        assertEquals("everdeep:hand_drill", result.get("id").getAsString());
        assertEquals(1, result.get("count").getAsInt());
        assertFalse(result.has("components"));
    }

    @Test
    void firstModelUpgradesKeepTheWearAndNameAndNeverRepairTheTool() {
        var table = new GearRarity.Crafting<CompoundTag>() {
            public GearRarity rarity(CompoundTag stack) {
                if (!id(stack).equals("everdeep:hand_drill")) return null;
                if (!stack.contains("everdeep:gear_rarity")) return GearRarity.COMMON;
                return GearItem.RARITY.parse(NbtOps.INSTANCE, stack.get("everdeep:gear_rarity")).getOrThrow();
            }
            public String id(CompoundTag stack) { return stack.getString("id"); }
            public CompoundTag copy(CompoundTag stack) { return stack.copy(); }
            public void setRarity(CompoundTag stack, GearRarity value) {
                stack.put("everdeep:gear_rarity", GearItem.RARITY.encodeStart(NbtOps.INSTANCE, value).getOrThrow());
            }
        };
        var tool = new CompoundTag();
        tool.putString("id", "everdeep:hand_drill");
        tool.putInt("minecraft:damage", 599);
        tool.putString("minecraft:custom_name", "North");
        var material = new CompoundTag();
        for (var id : List.of("copper_ingot", "gold_ingot", "diamond", "netherite_ingot")) {
            material.putString("id", "minecraft:" + id);
            var before = table.rarity(tool);
            var result = Siege.upgradeGear(List.of(material, tool), table).orElseThrow();
            assertEquals(before, table.rarity(tool));
            assertEquals(before.ordinal() + 1, table.rarity(result).ordinal());
            assertEquals(599, result.getInt("minecraft:damage"));
            assertEquals("North", result.getString("minecraft:custom_name"));
            tool = result;
        }
        assertEquals(2401, new HandDrill(table.rarity(tool), tool.getInt("minecraft:damage")).remaining());
        assertTrue(Siege.upgradeGear(List.of(tool, material), table).isEmpty());
    }
}
