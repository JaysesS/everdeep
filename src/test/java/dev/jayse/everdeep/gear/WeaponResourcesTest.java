package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Weapon;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.gear.GearResources.json;
import static org.junit.jupiter.api.Assertions.*;

class WeaponResourcesTest {
    @ParameterizedTest
    @CsvSource({"crossbow_turret,crossbow", "stone_launcher,dispenser"})
    void theUnlockedRecipeCreatesOneWeaponAndFourUpgradesKeepItsId(String weapon, String partId) throws IOException {
        var recipe = json("data/everdeep/recipe/" + weapon);
        assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString());
        var ingredients = new ArrayList<String>();
        recipe.getAsJsonArray("ingredients").forEach(i -> {
            var part = i.getAsJsonObject();
            ingredients.add(part.has("item") ? part.get("item").getAsString() : "#" + part.get("tag").getAsString());
        });
        assertEquals(7, ingredients.size());
        assertEquals(4, Collections.frequency(ingredients, "#minecraft:planks"));
        assertEquals(2, Collections.frequency(ingredients, "minecraft:iron_ingot"));
        assertTrue(ingredients.contains("minecraft:" + partId));
        var result = recipe.getAsJsonObject("result");
        assertEquals(1, result.get("count").getAsInt());
        assertFalse(result.has("components"));
        var id = "everdeep:" + weapon;
        assertEquals(id, result.get("id").getAsString());
        var table = GearResources.tableFor(id);
        var item = new CompoundTag();
        item.putString("id", id);
        for (var rarity : GearRarity.values()) {
            assertEquals(rarity, table.rarity(item));
            assertEquals(id, table.id(item));
            var material = new CompoundTag();
            material.putString("id", rarity.upgradeMaterial().orElse("minecraft:netherite_ingot"));
            var next = Siege.upgradeGear(List.of(item, material), table);
            if (rarity == GearRarity.LEGENDARY) assertTrue(next.isEmpty());
            else item = next.orElseThrow();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"turret", "stone_launcher"})
    void multipleShotsOnTheSameTickIgnoreOnlyTheHitCooldown(String weapon) throws IOException {
        var damage = json("data/everdeep/damage_type/" + weapon);
        assertEquals("never", damage.get("scaling").getAsString());
        for (var tag : List.of("is_projectile", "bypasses_cooldown")) {
            var list = json("data/minecraft/tags/damage_type/" + tag);
            assertFalse(list.get("replace").getAsBoolean());
            assertTrue(list.getAsJsonArray("values").asList().stream()
                    .anyMatch(id -> id.getAsString().equals("everdeep:" + weapon)));
        }
    }

    @ParameterizedTest
    @CsvSource({"TURRET,crossbow_turret,turret", "LAUNCHER,stone_launcher,launcher"})
    void theWeaponHasAVisibleModelAndReportsRangeIntervalAndItsSingleStack(Weapon.Kind kind, String block,
                                                                         String prefix) throws IOException {
        var id = "everdeep:block/" + block;
        assertEquals(id, json("assets/everdeep/blockstates/" + block).getAsJsonObject("variants")
                .getAsJsonObject("").get("model").getAsString());
        assertEquals(id, json("assets/everdeep/models/item/" + block).get("parent").getAsString());
        var model = json("assets/everdeep/models/block/" + block);
        assertFalse(model.getAsJsonArray("elements").isEmpty());
        for (var texture : model.getAsJsonObject("textures").entrySet()) {
            String name = texture.getValue().getAsString().replace(':', '/');
            assertNotNull(getClass().getResource("/assets/" + name.split("/")[0] + "/textures/"
                    + name.substring(name.indexOf('/') + 1) + ".png"));
        }
        for (var lang : List.of("ru_ru", "en_us")) {
            var names = json("assets/everdeep/lang/" + lang);
            assertFalse(names.get("block.everdeep." + block).getAsString().isBlank());
            assertFalse(names.get("everdeep.turret.stats").getAsString().isBlank());
            if (kind == Weapon.Kind.LAUNCHER) assertFalse(names.get("everdeep.launcher.hit").getAsString().isBlank());
            for (var key : List.of("use", "ammo", "shot", "base_only")) {
                assertFalse(names.get("everdeep." + prefix + "." + key).getAsString().isBlank());
            }
        }
        for (var rarity : GearRarity.values()) {
            var weapon = new Weapon(kind, rarity, 0, 0, 0);
            assertEquals(Component.translatable("everdeep.turret.stats", weapon.range(), weapon.interval() / 20.0),
                    WeaponItem.stats(weapon));
            assertEquals(Component.translatable("everdeep." + prefix + ".ammo", 0, 64), WeaponItem.ammo(weapon));
        }
    }
}
