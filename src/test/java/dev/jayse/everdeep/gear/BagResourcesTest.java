package dev.jayse.everdeep.gear;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.GearRarity;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class BagResourcesTest {
    @Test
    void bothRecipesAreGrantedToEachNewPlayerEvenWithLimitedCrafting() throws IOException {
        var grant = json("data/everdeep/advancement/recipes/bags");
        var criteria = grant.getAsJsonObject("criteria");
        assertEquals(1, criteria.size());
        var criterion = criteria.entrySet().iterator().next().getValue().getAsJsonObject();
        assertEquals("minecraft:tick", criterion.get("trigger").getAsString());
        assertFalse(criterion.has("conditions"));
        var recipes = grant.getAsJsonObject("rewards").getAsJsonArray("recipes");
        assertEquals(Set.of("everdeep:miners_bag", "everdeep:backpack"),
                Set.of(recipes.get(0).getAsString(), recipes.get(1).getAsString()));
    }

    @Test
    void menuDataReconstructsTheRightSizeAndLocksTheHandSlotOnBothSides() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var kind : Bag.Kind.values()) {
                for (var rarity : GearRarity.values()) {
                    for (int held : List.of(5, 40)) {
                        var server = new Bag(kind, rarity).open(held);
                        BagMenu.OPEN.encode(buffer, server);
                        var client = BagMenu.OPEN.decode(buffer);
                        assertEquals(server, client);
                        assertEquals(server.bag().slots(), client.bag().slots());
                        assertFalse(client.canSwap(0, held));
                        assertFalse(buffer.isReadable());
                    }
                }
            }
        } finally {
            buffer.release();
        }
    }

    @Test
    void persistedRarityRestoresTheLocalizedAndColoredLabel() {
        for (var level : GearRarity.values()) {
            var saved = GearItem.RARITY.encodeStart(NbtOps.INSTANCE, level).getOrThrow();
            var restored = GearItem.RARITY.parse(NbtOps.INSTANCE, saved).getOrThrow();
            assertEquals(level, restored);
            var label = GearItem.rarityName(restored);
            var key = assertInstanceOf(TranslatableContents.class, label.getContents()).getKey();
            assertEquals("everdeep.rarity." + level.id(), key);
            assertNotNull(label.getStyle().getColor());
        }
        assertTrue(GearItem.RARITY.parse(NbtOps.INSTANCE, StringTag.valueOf("sixth")).isError());
    }

    private JsonObject json(String path) throws IOException {
        try (var input = getClass().getResourceAsStream("/" + path + ".json")) {
            assertNotNull(input, path);
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @ParameterizedTest
    @CsvSource({"miners_bag,3,iron_ingot", "backpack,5,chest"})
    void firstModelRecipesFitTheTableAndMakeOneOrdinaryBag(String name, int leather, String extra) throws IOException {
        var recipe = json("data/everdeep/recipe/" + name);
        assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString());
        var items = new ArrayList<String>();
        recipe.getAsJsonArray("ingredients").forEach(i -> items.add(i.getAsJsonObject().get("item").getAsString()));
        assertEquals(leather + 3, items.size());
        assertTrue(items.size() <= 9);
        assertEquals(leather, Collections.frequency(items, "minecraft:leather"));
        assertEquals(2, Collections.frequency(items, "minecraft:string"));
        assertEquals(1, Collections.frequency(items, "minecraft:" + extra));
        var result = recipe.getAsJsonObject("result");
        assertEquals("everdeep:" + name, result.get("id").getAsString());
        assertEquals(1, result.get("count").getAsInt());
        assertFalse(result.has("components"));
    }

    @Test
    void firstModelUsesOneSuccessiveMaterialForEachOfFourUpgrades() throws IOException {
        assertEquals("everdeep:bag_upgrade", json("data/everdeep/recipe/bag_upgrade").get("type").getAsString());
        assertEquals(List.of("minecraft:copper_ingot", "minecraft:gold_ingot", "minecraft:diamond", "minecraft:netherite_ingot"),
                List.of(GearRarity.values()).stream().flatMap(level -> level.upgradeMaterial().stream()).toList());
    }

    @Test
    void namesAndRarityColorsAreAvailableInBothLanguages() throws IOException {
        var ru = json("assets/everdeep/lang/ru_ru");
        var en = json("assets/everdeep/lang/en_us");
        assertEquals("Шахтёрская сумка", ru.get("item.everdeep.miners_bag").getAsString());
        assertEquals("Походный рюкзак", ru.get("item.everdeep.backpack").getAsString());
        var colors = List.of(0xffffff, 0x55ff55, 0x5599ff, 0xd580ff, 0xff982e);
        var names = List.of("Обычная", "Необычная", "Редкая", "Эпическая", "Легендарная");
        for (var level : GearRarity.values()) {
            var key = "everdeep.rarity." + level.id();
            assertEquals(names.get(level.ordinal()), ru.get(key).getAsString());
            assertFalse(en.get(key).getAsString().isBlank());
            assertEquals(colors.get(level.ordinal()), GearItem.rarityName(level).getStyle().getColor().getValue());
        }
        for (var kind : Bag.Kind.values()) {
            var name = kind.path();
            assertFalse(en.get("item.everdeep." + name).getAsString().isBlank());
            var model = json("assets/everdeep/models/item/" + name);
            assertEquals("everdeep:item/" + name, model.getAsJsonObject("textures").get("layer0").getAsString());
            assertNotNull(getClass().getResource("/assets/everdeep/textures/item/" + name + ".png"));
        }
    }
}
