package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.LavaCooler;
import dev.jayse.everdeep.siege.Siege;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.gear.GearResources.json;
import static org.junit.jupiter.api.Assertions.*;

class LavaCoolerResourcesTest {
    @Test
    void firstModelAnOrdinaryCoolerIsAvailableFromTheFirstTick() throws IOException {
        var unlock = json("data/everdeep/advancement/recipes/lava_cooler");
        assertEquals("minecraft:tick", unlock.getAsJsonObject("criteria").getAsJsonObject("join")
                .get("trigger").getAsString());
        var recipe = json("data/everdeep/recipe/lava_cooler");
        assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString());
        var items = new ArrayList<String>();
        recipe.getAsJsonArray("ingredients").forEach(i -> items.add(i.getAsJsonObject().get("item").getAsString()));
        assertEquals(4, items.size());
        assertEquals(2, Collections.frequency(items, "minecraft:copper_ingot"));
        assertTrue(items.containsAll(List.of("minecraft:iron_ingot", "minecraft:water_bucket")));
        var result = recipe.getAsJsonObject("result");
        assertEquals("everdeep:lava_cooler", result.get("id").getAsString());
        assertEquals("everdeep:lava_cooler", unlock.getAsJsonObject("rewards").getAsJsonArray("recipes")
                .get(0).getAsString());
        assertEquals(1, result.get("count").getAsInt());
        assertFalse(result.has("components"));
    }

    @Test
    void theIconAndControlHintAreAvailableInBothLanguages() throws IOException {
        var model = json("assets/everdeep/models/item/lava_cooler");
        assertEquals("everdeep:item/lava_cooler", model.getAsJsonObject("textures").get("layer0").getAsString());
        assertNotNull(getClass().getResource("/assets/everdeep/textures/item/lava_cooler.png"));
        for (var locale : List.of("ru_ru", "en_us")) {
            var labels = json("assets/everdeep/lang/" + locale);
            assertFalse(labels.get("item.everdeep.lava_cooler").getAsString().isBlank());
            assertFalse(labels.get("everdeep.lava_cooler.use").getAsString().isBlank());
            assertEquals(2, labels.get("everdeep.lava_cooler.remaining").getAsString().split("%s", -1).length - 1);
        }
    }

    @Test
    void upgradingAnEmptyCoolerPreservesSpentUsesForEachNewCapacity() {
        var table = GearResources.tableFor("everdeep:lava_cooler");
        var item = new CompoundTag();
        item.putString("id", "everdeep:lava_cooler");
        int spent = 0;
        for (var rarity : GearRarity.values()) {
            assertEquals(rarity, table.rarity(item));
            var cooler = new LavaCooler(rarity, spent);
            assertEquals(rarity == GearRarity.LEGENDARY ? 16 : 8, cooler.remaining());
            spent = cooler.capacity();
            item.put("everdeep:cooler_uses", LavaCoolerItem.USES.encodeStart(NbtOps.INSTANCE, spent).getOrThrow());
            if (rarity != GearRarity.LEGENDARY) {
                var added = new CompoundTag();
                added.putString("id", rarity.upgradeMaterial().orElseThrow());
                item = Siege.upgradeGear(List.of(item, added), table).orElseThrow();
            }
            int saved = LavaCoolerItem.USES.parse(NbtOps.INSTANCE, item.get("everdeep:cooler_uses")).getOrThrow();
            assertEquals(spent, saved);
        }
        assertTrue(LavaCoolerItem.USES.parse(NbtOps.INSTANCE, IntTag.valueOf(-1)).isError());
        assertTrue(LavaCoolerItem.USES.parse(NbtOps.INSTANCE, IntTag.valueOf(49)).isError());
    }

    @Test
    void theOwnerCanTellOneUseFromZeroEvenOnALegendaryCooler() {
        for (var rarity : GearRarity.values()) {
            int capacity = new LavaCooler(rarity, 0).capacity();
            assertEquals(13, LavaCoolerItem.barWidth(new LavaCooler(rarity, 0)));
            for (int left = 1; left >= 0; left--) {
                var cooler = new LavaCooler(rarity, capacity - left);
                assertEquals(Component.translatable("everdeep.lava_cooler.remaining", left, capacity),
                        LavaCoolerItem.remaining(cooler));
                assertEquals(left > 0, LavaCoolerItem.barWidth(cooler) > 0);
            }
        }
    }
}
