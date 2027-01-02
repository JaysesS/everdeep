package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.PermanentRewards;
import dev.jayse.everdeep.siege.Siege;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.gear.GearResources.json;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillResourcesTest {
    @Test
    void thePartialCoalSurvivesPackingAndUpgradingWithoutRounding() {
        var packed = new AutoDrill.Dismantled(GearRarity.COMMON, AutoDrill.BLOCKS_PER_COAL * 2L - 1);
        assertEquals(1, packed.coal());
        var item = new CompoundTag();
        item.putString("id", "everdeep:auto_drill");
        item.put("everdeep:drill_fuel", AutoDrillItem.FUEL.encodeStart(NbtOps.INSTANCE, packed.remainder()).getOrThrow());
        var copper = new CompoundTag();
        copper.putString("id", "minecraft:copper_ingot");
        var table = GearResources.tableFor("everdeep:auto_drill");
        var upgraded = Siege.upgradeGear(List.of(item, copper), table).orElseThrow();
        var remaining = AutoDrillItem.FUEL.parse(NbtOps.INSTANCE, upgraded.get("everdeep:drill_fuel")).getOrThrow();
        assertEquals(packed.remainder(), remaining);
        assertTrue(AutoDrillItem.FUEL.parse(NbtOps.INSTANCE, IntTag.valueOf(0)).isError());
        assertTrue(AutoDrillItem.FUEL.parse(NbtOps.INSTANCE, IntTag.valueOf(AutoDrill.BLOCKS_PER_COAL)).isError());
        var siege = new Siege(ZOMBIES);
        var pos = new Cell(12, 41, 52);
        assertTrue(siege.installDrill(Siege.Dimension.MINING, pos, table.rarity(upgraded), remaining, () -> true));
        var again = siege.dismantleDrill(pos, () -> true).orElseThrow();
        assertEquals(0, again.coal());
        assertEquals(remaining, again.remainder());
        assertEquals(GearRarity.UNCOMMON, again.rarity());
    }

    @Test
    void firstModelAnUnlockedTableRecipeBuildsOneOrdinaryDrill() throws IOException {
        var recipe = json("data/everdeep/recipe/auto_drill");
        assertEquals("everdeep:permanent_shapeless", recipe.get("type").getAsString());
        var items = new ArrayList<String>();
        recipe.getAsJsonArray("ingredients").forEach(i -> items.add(i.getAsJsonObject().get("item").getAsString()));
        assertEquals(8, items.size());
        assertEquals(4, Collections.frequency(items, "minecraft:iron_ingot"));
        assertEquals(2, Collections.frequency(items, "minecraft:copper_ingot"));
        assertTrue(items.contains("minecraft:piston"));
        assertTrue(items.contains("minecraft:furnace"));
        var result = recipe.getAsJsonObject("result");
        assertEquals("everdeep:auto_drill", result.get("id").getAsString());
        assertEquals(1, result.get("count").getAsInt());
        assertFalse(result.has("components"));
    }

    @Test
    void theLocalReadoutReportsSizeSpeedDepthAndUnspentFuelDownToOneBlock() {
        for (var rarity : GearRarity.values()) {
            var state = new AutoDrill.State(rarity, 2 * AutoDrill.BLOCKS_PER_COAL + 1, 13, 0, 0, 0, Set.of());
            assertEquals(Component.translatable("everdeep.auto_drill.speed", state.side(), state.side(), state.seconds()),
                    AutoDrillItem.speed(state));
            assertEquals(Component.translatable("everdeep.auto_drill.status", 13, 2L, 1L, AutoDrill.BLOCKS_PER_COAL),
                    AutoDrillItem.status(state));
        }
    }

    @Test
    void theDeviceHasABlockAnItemAndInstructionsInBothLanguages() throws IOException {
        var variants = json("assets/everdeep/blockstates/auto_drill").getAsJsonObject("variants");
        assertEquals("everdeep:block/auto_drill", variants.getAsJsonObject("").get("model").getAsString());
        var item = json("assets/everdeep/models/item/auto_drill");
        assertEquals("everdeep:block/auto_drill", item.get("parent").getAsString());
        var textures = json("assets/everdeep/models/block/auto_drill").getAsJsonObject("textures");
        for (var face : List.of("side", "top", "bottom")) {
            var id = textures.get(face).getAsString();
            assertEquals("everdeep:block/auto_drill_" + face, id);
            assertNotNull(getClass().getResource("/assets/everdeep/textures/block/auto_drill_" + face + ".png"));
        }
        for (var locale : List.of("ru_ru", "en_us")) {
            var labels = json("assets/everdeep/lang/" + locale);
            var hint = labels.get("everdeep.auto_drill.use").getAsString();
            assertTrue(hint.contains(locale.equals("ru_ru") ? "без угля" : "without coal"), hint);
            assertFalse(labels.get("block.everdeep.auto_drill").getAsString().isBlank());
            for (var key : List.of("speed", "status", "use", "mine_only", "no_core", "dismantle", "location")) {
                assertFalse(labels.get("everdeep.auto_drill." + key).getAsString().isBlank());
            }
        }
    }

    @Test
    void firstModelAnUpgradedDrillCanBeInstalledAtEachOfTheFiveGrades() throws IOException {
        var item = new CompoundTag();
        var result = json("data/everdeep/recipe/auto_drill").getAsJsonObject("result");
        item.putString("id", result.get("id").getAsString());
        var table = GearResources.tableFor("everdeep:auto_drill");
        var ingredient = new CompoundTag();
        var materials = List.of("copper_ingot", "gold_ingot", "diamond", "netherite_ingot");
        var siege = new Siege(ZOMBIES);
        var closed = new Siege(ZOMBIES);
        siege.restorePermanent(new PermanentRewards(Set.of(PermanentRewards.Reward.CROSSBOW_TURRET,
                PermanentRewards.Reward.AUTO_DRILL), List.of(), 0, Map.of(), List.of(), 0));
        for (var level : GearRarity.values()) {
            assertFalse(closed.canCraft(table.id(item)));
            assertTrue(siege.canCraft(table.id(item)));
            assertEquals(level, table.rarity(item));
            var pos = new Cell(16 * level.ordinal(), 70, 0);
            assertTrue(siege.installDrill(Siege.Dimension.MINING, pos, table.rarity(item), () -> true));
            assertEquals(level, siege.drillAt(pos).orElseThrow().rarity());
            if (level != GearRarity.LEGENDARY) {
                ingredient.putString("id", "minecraft:" + materials.get(level.ordinal()));
                item = Siege.upgradeGear(List.of(item, ingredient), table).orElseThrow();
            }
        }
        assertTrue(Siege.upgradeGear(List.of(item, ingredient), table).isEmpty());
    }
}
