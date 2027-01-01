package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.gear.GearResources.json;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactResourcesTest {
    @ParameterizedTest
    @EnumSource(Artifacts.Kind.class)
    void anUnlockedRecipeProducesOneArtifactThatBothBagsAcceptAndTheTableUpgrades(Artifacts.Kind kind)
            throws IOException {
        var path = kind.path();
        var id = "everdeep:" + path;
        var recipe = json("data/everdeep/recipe/" + path);
        var result = recipe.getAsJsonObject("result");
        assertEquals(id, result.get("id").getAsString());
        assertEquals(1, result.get("count").getAsInt());
        assertFalse(result.has("components"));

        var tag = json("data/everdeep/tags/item/artifacts").getAsJsonArray("values");
        var cargo = BagItem.cargo(id, false, 0, false, name -> name.equals("everdeep:artifacts")
                && tag.asList().stream().anyMatch(entry -> entry.getAsString().equals(id)));
        assertEquals(Bag.Cargo.ARTIFACT, cargo);
        for (var bag : Bag.Kind.values()) assertTrue(new Bag(bag, GearRarity.COMMON).accepts(cargo));
        assertEquals(Bag.Cargo.STORAGE, BagItem.cargo(id, false, 0, true, name -> true));
        assertEquals(Bag.Cargo.STORAGE, BagItem.cargo("minecraft:shulker_box", false, 0, false, name -> false));
        assertEquals(Bag.Cargo.OTHER, BagItem.cargo("minecraft:chest", true, 0, false, name -> false));
        assertEquals(Bag.Cargo.STORAGE, BagItem.cargo("minecraft:chest", true, 1, false, name -> false));

        var table = GearResources.tableFor(id);
        var item = new CompoundTag();
        item.putString("id", id);
        for (var rarity : GearRarity.values()) {
            assertEquals(rarity, table.rarity(item));
            assertEquals(id, table.id(item));
            var upgrade = new CompoundTag();
            upgrade.putString("id", rarity.upgradeMaterial().orElse("minecraft:netherite_ingot"));
            var next = Siege.upgradeGear(List.of(item, upgrade), table);
            if (rarity == GearRarity.LEGENDARY) assertTrue(next.isEmpty());
            else item = next.orElseThrow();
        }
        var model = json("assets/everdeep/models/item/" + path);
        assertEquals("everdeep:item/" + path, model.getAsJsonObject("textures").get("layer0").getAsString());
        assertNotNull(getClass().getResource("/assets/everdeep/textures/item/" + path + ".png"));
        for (var locale : List.of("ru_ru", "en_us")) {
            var labels = json("assets/everdeep/lang/" + locale);
            assertFalse(labels.get("item.everdeep." + path).getAsString().isBlank());
            assertFalse(labels.get("everdeep.artifact.limit").getAsString().isBlank());
            assertTrue(labels.get("everdeep.artifact." + path).getAsString().contains("%s"));
        }
    }

    private List<String> ingredients(Artifacts.Kind kind) throws IOException {
        var recipe = json("data/everdeep/recipe/" + kind.path());
        assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString());
        var parts = new ArrayList<String>();
        recipe.getAsJsonArray("ingredients").forEach(i -> parts.add(i.getAsJsonObject().get("item").getAsString()));
        parts.sort(null);
        return parts;
    }

    @Test
    void scenario34FeatherRecipeAndProtectionAreVisibleAtEveryRarity() throws IOException {
        assertEquals(List.of("minecraft:amethyst_shard", "minecraft:feather", "minecraft:gold_nugget",
                "minecraft:string"), ingredients(Artifacts.Kind.FEATHER));
        int percent = 20;
        for (var rarity : GearRarity.values()) {
            assertEquals(Component.translatable("everdeep.artifact.feather", percent),
                    ArtifactItem.effect(Artifacts.Kind.FEATHER, rarity));
            percent += 20;
        }
    }

    @Test
    void scenario33TheTwoWardsHaveDifferentIngredientsAndShowTheFiveReductions() throws IOException {
        for (var kind : List.of(Artifacts.Kind.FIRE_WARD, Artifacts.Kind.ARCHER_WARD)) {
            var parts = ingredients(kind);
            assertEquals(4, parts.size());
            assertTrue(parts.remove("minecraft:string"));
            assertTrue(parts.remove("minecraft:amethyst_shard"));
            assertTrue(parts.remove("minecraft:gold_nugget"));
            assertEquals(kind == Artifacts.Kind.FIRE_WARD ? "minecraft:magma_cream" : "minecraft:arrow", parts.getFirst());
            for (var rarity : GearRarity.values()) {
                assertEquals(Component.translatable("everdeep.artifact." + kind.path(), kind.bonus(rarity)),
                        ArtifactItem.effect(kind, rarity));
            }
        }
    }

    @Test
    void windRingShowsWalkingAndSprintingBonusFromTheUnlockedRecipeOnwards() throws IOException {
        var ring = Artifacts.Kind.WIND_RING;
        assertEquals(List.of("minecraft:amethyst_shard", "minecraft:gold_nugget", "minecraft:string",
                "minecraft:wind_charge"), ingredients(ring));
        for (var rarity : GearRarity.values()) {
            assertEquals(Component.translatable("everdeep.artifact.wind_ring", ring.bonus(rarity)),
                    ArtifactItem.effect(ring, rarity));
        }
    }

    @Test
    void anOpenBagUsesTheCurrentSlotsEvenWhenTheOffhandItemHasNotBeenUpdated() {
        for (var kind : Bag.Kind.values()) {
            for (int held : List.of(0, 40)) {
                var open = new Bag(kind, GearRarity.COMMON).open(held);
                var bag = new CompoundTag();
                var other = new CompoundTag();
                var talisman = new CompoundTag();
                talisman.putString("id", "everdeep:master_talisman");
                var full = List.of(talisman);
                var empty = List.<CompoundTag>of();
                var slots = new ArrayList<>(full);
                var inventory = Map.of(held, bag, 1, other);
                assertEquals(full, BagMenu.visibleContents(open, inventory::get, bag, empty, slots));
                assertEquals(empty, BagMenu.visibleContents(open, inventory::get, other, empty, slots));
                slots.clear();
                assertEquals(empty, BagMenu.visibleContents(open, inventory::get, bag, full, slots));
                assertEquals(full, BagMenu.visibleContents(open, inventory::get, other, full, slots));
            }
        }
    }

    @Test
    void masterTalismanShowsItsChancePerPointOfWear() throws IOException {
        var talisman = Artifacts.Kind.MASTER_TALISMAN;
        assertEquals(List.of("minecraft:amethyst_shard", "minecraft:gold_nugget", "minecraft:iron_ingot",
                "minecraft:string"), ingredients(talisman));
        for (var rarity : GearRarity.values()) {
            assertEquals(Component.translatable("everdeep.artifact.master_talisman", talisman.bonus(rarity)),
                    ArtifactItem.effect(talisman, rarity));
        }
    }

    @Test
    void scenario35BothRingsShowThePermanentOrMaximumBonusAndTheDrillAcceptsEfficiency() throws IOException {
        for (var ring : List.of(Artifacts.Kind.MINER_RING, Artifacts.Kind.PROSPECTOR_RING)) {
            var material = ring == Artifacts.Kind.MINER_RING ? "minecraft:iron_pickaxe" : "minecraft:raw_gold";
            assertEquals(List.of("minecraft:amethyst_shard", "minecraft:gold_nugget", material, "minecraft:string"),
                    ingredients(ring));
            for (var rarity : GearRarity.values()) {
                assertEquals(Component.translatable("everdeep.artifact." + ring.path(), ring.bonus(rarity)),
                        ArtifactItem.effect(ring, rarity));
            }
        }
        var tag = json("data/minecraft/tags/item/enchantable/mining");
        assertFalse(tag.get("replace").getAsBoolean());
        assertEquals(List.of("everdeep:hand_drill"),
                tag.getAsJsonArray("values").asList().stream().map(value -> value.getAsString()).toList());
        for (var locale : List.of("en_us", "ru_ru")) {
            var labels = json("assets/everdeep/lang/" + locale);
            assertTrue(labels.get("everdeep.mining.bonus").getAsString().contains("%s%%"));
            assertTrue(labels.get("everdeep.artifact.series").getAsString().contains("5"));
        }
    }
}
