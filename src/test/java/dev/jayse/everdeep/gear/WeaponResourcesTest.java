package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.PermanentRewards;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Weapon;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.gear.GearResources.json;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class WeaponResourcesTest {
    @ParameterizedTest
    @CsvSource({"crossbow_turret,crossbow,4,2", "stone_launcher,dispenser,4,2", "piston_pusher,piston,2,1"})
    void theUnlockedRecipeCreatesOneWeaponAndFourUpgradesKeepItsId(String weapon, String partId,
                                                                  int planks, int ingots) throws IOException {
        var recipe = json("data/everdeep/recipe/" + weapon);
        assertEquals("everdeep:permanent_shapeless", recipe.get("type").getAsString());
        var ingredients = new ArrayList<String>();
        recipe.getAsJsonArray("ingredients").forEach(i -> {
            var part = i.getAsJsonObject();
            ingredients.add(part.has("item") ? part.get("item").getAsString() : "#" + part.get("tag").getAsString());
        });
        assertEquals(1 + planks + ingots, ingredients.size());
        assertEquals(planks, Collections.frequency(ingredients, "#minecraft:planks"));
        assertEquals(ingots, Collections.frequency(ingredients, "minecraft:iron_ingot"));
        assertTrue(ingredients.contains("minecraft:" + partId));
        var result = recipe.getAsJsonObject("result");
        assertEquals(1, result.get("count").getAsInt());
        assertFalse(result.has("components"));
        var id = "everdeep:" + weapon;
        assertEquals(id, result.get("id").getAsString());
        var closed = new Siege(ZOMBIES);
        assertFalse(closed.canCraft(id));
        var opened = new Siege(ZOMBIES);
        var reward = PermanentRewards.Reward.valueOf(weapon.toUpperCase(java.util.Locale.ROOT));
        opened.restorePermanent(new PermanentRewards(Set.of(reward), List.of(), 0, Map.of(), List.of(), 0));
        assertTrue(opened.canCraft(id));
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
            else {
                item = next.orElseThrow();
                assertTrue(opened.canCraft(table.id(item)));
                assertFalse(closed.canCraft(table.id(item)));
            }
        }
    }

    @Test
    void thePusherShowsItsDistanceAndDelayWithoutAnyAmmo() throws IOException {
        for (var rarity : GearRarity.values()) {
            var pusher = new Weapon(Weapon.Kind.PUSHER, rarity, 0, 0, 0);
            assertEquals(Component.translatable("everdeep.pusher.stats", pusher.pushDistance(), pusher.interval() / 20.0),
                    WeaponItem.stats(pusher));
        }
        for (var lang : List.of("ru_ru", "en_us")) {
            var names = json("assets/everdeep/lang/" + lang);
            assertFalse(names.get("block.everdeep.piston_pusher").getAsString().isBlank());
            for (var key : List.of("stats", "use", "base_only")) {
                assertFalse(names.get("everdeep.pusher." + key).getAsString().isBlank());
            }
        }
    }

    @Test
    void thePusherModelTurnsItsFrontTowardsTheFourHorizontalDirections() throws IOException {
        var id = "everdeep:block/piston_pusher";
        var variants = json("assets/everdeep/blockstates/piston_pusher").getAsJsonObject("variants");
        int angle = 0;
        for (var face : List.of("north", "east", "south", "west")) {
            var variant = variants.getAsJsonObject("facing=" + face);
            assertEquals(id, variant.get("model").getAsString());
            assertEquals(angle, variant.has("y") ? variant.get("y").getAsInt() : 0);
            angle += 90;
        }
        assertEquals(id, json("assets/everdeep/models/item/piston_pusher").get("parent").getAsString());
        var model = json("assets/everdeep/models/block/piston_pusher");
        assertFalse(model.getAsJsonArray("elements").isEmpty());
        assertEquals(id, model.getAsJsonObject("textures").get("particle").getAsString());
        assertNotNull(getClass().getResource("/assets/everdeep/textures/block/piston_pusher.png"));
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
