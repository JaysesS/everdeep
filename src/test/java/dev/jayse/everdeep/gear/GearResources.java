package dev.jayse.everdeep.gear;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.jayse.everdeep.siege.GearRarity;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

import static org.junit.jupiter.api.Assertions.assertNotNull;

final class GearResources {
    static JsonObject json(String path) throws IOException {
        try (var input = GearResources.class.getResourceAsStream("/" + path + ".json")) {
            assertNotNull(input, path);
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    static GearRarity.Crafting<CompoundTag> tableFor(String expected) {
        return new GearRarity.Crafting<CompoundTag>() {
            public GearRarity rarity(CompoundTag stack) {
                if (!id(stack).equals(expected)) return null;
                if (!stack.contains("everdeep:gear_rarity")) return GearRarity.COMMON;
                return GearItem.RARITY.parse(NbtOps.INSTANCE, stack.get("everdeep:gear_rarity")).getOrThrow();
            }
            public String id(CompoundTag stack) { return stack.getString("id"); }
            public CompoundTag copy(CompoundTag stack) { return stack.copy(); }
            public void setRarity(CompoundTag stack, GearRarity value) {
                stack.put("everdeep:gear_rarity", GearItem.RARITY.encodeStart(NbtOps.INSTANCE, value).getOrThrow());
            }
        };
    }
}
