package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Jetpack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.gear.GearResources.json;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static net.minecraft.world.entity.EquipmentSlot.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JetpackResourcesTest {
    @ParameterizedTest
    @EnumSource(InteractionHand.class)
    void scenario46ThePackOnlyReplacesTheChestplate(InteractionHand used) {
        var item = mock(JetpackItem.class, CALLS_REAL_METHODS);
        var set = new EnumMap<>(Map.of(HEAD, 2, CHEST, 6, LEGS, 5, FEET, 2));
        var slot = assertInstanceOf(Equipable.class, item).getEquipmentSlot();
        assertEquals(CHEST, slot);
        var success = InteractionResultHolder.<ItemStack>success(null);
        var hand = new int[]{0};
        // Stand in for the vanilla slot exchange while running the real right-click handler.
        doAnswer(call -> {
            hand[0] = set.remove(slot);
            return success;
        }).when(item).swapWithEquipmentSlot(item, null, null, used);
        assertSame(success, item.use(null, null, used));
        assertEquals(6, hand[0]);
        assertEquals(Map.of(HEAD, 2, LEGS, 5, FEET, 2), set);
        assertEquals(9, set.values().stream().mapToInt(Integer::intValue).sum());
        set.put(slot, hand[0]);
        assertEquals(15, set.values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void upgradesKeepTheTimeAlreadySpentInFlight() {
        var table = GearResources.tableFor("everdeep:jetpack");
        var item = new CompoundTag();
        item.putString("id", "everdeep:jetpack");
        item.put("everdeep:jetpack_spent", JetpackItem.SPENT.codecOrThrow().encodeStart(NbtOps.INSTANCE, 79).getOrThrow());
        for (var material : List.of("copper_ingot", "gold_ingot", "diamond", "netherite_ingot")) {
            var addition = new CompoundTag();
            addition.putString("id", "minecraft:" + material);
            var upgraded = Siege.upgradeGear(List.of(item, addition), table).orElseThrow();
            int spent = JetpackItem.SPENT.codecOrThrow().parse(NbtOps.INSTANCE, upgraded.get("everdeep:jetpack_spent")).getOrThrow();
            assertEquals(79, spent);
            assertEquals(new Jetpack(table.rarity(item), spent).remaining() + 20,
                    new Jetpack(table.rarity(upgraded), spent).remaining());
            item = upgraded;
        }
        assertEquals(GearRarity.LEGENDARY, table.rarity(item));
        assertTrue(JetpackItem.SPENT.codecOrThrow().parse(NbtOps.INSTANCE, IntTag.valueOf(-1)).isError());
        assertTrue(JetpackItem.SPENT.codecOrThrow().parse(NbtOps.INSTANCE, IntTag.valueOf(161)).isError());
    }

    @Test
    void secondsInTheTooltipAndHudDistinguishTheLastTickFromZero() {
        for (int spent : List.of(0, 1, 79, 80)) {
            var pack = new Jetpack(GearRarity.COMMON, spent);
            var expected = switch (spent) {
                case 0 -> "4";
                case 1 -> "3.95";
                case 79 -> "0.05";
                default -> "0";
            };
            assertEquals(Component.translatable("everdeep.jetpack.time", expected), JetpackItem.time(pack));
        }
    }

    @Test
    void firstModelAnOrdinaryPackIsCraftableFromTheStart() throws IOException {
        var unlock = json("data/everdeep/advancement/recipes/jetpack");
        assertEquals("minecraft:tick", unlock.getAsJsonObject("criteria").getAsJsonObject("join")
                .get("trigger").getAsString());
        assertEquals("everdeep:jetpack", unlock.getAsJsonObject("rewards").getAsJsonArray("recipes")
                .get(0).getAsString());
        var recipe = json("data/everdeep/recipe/jetpack");
        assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString());
        var parts = new ArrayList<String>();
        recipe.getAsJsonArray("ingredients").forEach(i -> parts.add(i.getAsJsonObject().get("item").getAsString()));
        assertEquals(9, parts.size());
        assertEquals(4, Collections.frequency(parts, "minecraft:iron_ingot"));
        assertEquals(2, Collections.frequency(parts, "minecraft:copper_ingot"));
        assertEquals(2, Collections.frequency(parts, "minecraft:redstone"));
        assertTrue(parts.contains("minecraft:leather"));
        var result = recipe.getAsJsonObject("result");
        assertEquals("everdeep:jetpack", result.get("id").getAsString());
        assertEquals(1, result.get("count").getAsInt());
        assertFalse(result.has("components"));
    }

    @Test
    void theSlotControlsSpeedAndRemainingTimeAreExplainedInBothLanguages() throws IOException {
        var model = json("assets/everdeep/models/item/jetpack");
        assertEquals("everdeep:item/jetpack", model.getAsJsonObject("textures").get("layer0").getAsString());
        assertNotNull(getClass().getResource("/assets/everdeep/textures/item/jetpack.png"));
        for (var locale : List.of("ru_ru", "en_us")) {
            var labels = json("assets/everdeep/lang/" + locale);
            assertFalse(labels.get("item.everdeep.jetpack").getAsString().isBlank());
            assertFalse(labels.get("everdeep.jetpack.use").getAsString().isBlank());
            assertTrue(labels.get("everdeep.jetpack.speed").getAsString().contains("%s"));
            assertTrue(labels.get("everdeep.jetpack.time").getAsString().contains("%s"));
        }
    }

    @Test
    void scenario47RelogAndUpgradingPreserveTheChargeAndTheOddTickOfSupport() throws IOException {
        var miner = new Participant(new UUID(47, 1), Siege.Dimension.MINING, true, false, notice -> {});
        var siege = new Siege(ZOMBIES);
        var pack = new Jetpack(GearRarity.COMMON, 78);
        var half = siege.recharge(miner, pack, true, false).orElseThrow();
        var used = siege.thrust(miner, half, true, true).orElseThrow().pack();
        assertEquals(1, used.remaining());
        assertTrue(used.halfTick());

        var chest = new JetpackStack();
        JetpackItem.save(chest, used);
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(chest.store(), new DataOutputStream(bytes));
        var stored = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        var restored = JetpackStack.load(stored);
        assertEquals(used, restored.charge());
        assertEquals(Component.translatable("everdeep.jetpack.time", "0.05"), JetpackItem.time(restored.charge()));
        var copper = new CompoundTag();
        copper.putString("id", "minecraft:copper_ingot");
        var table = GearResources.tableFor("everdeep:jetpack");
        var upgraded = JetpackStack.load(Siege.upgradeGear(List.of(stored, copper), table).orElseThrow());
        assertEquals(21, upgraded.charge().remaining());
        var rejoined = new Siege(ZOMBIES);
        var home = new Participant(miner.id(), Siege.Dimension.OVERWORLD, true, false, notice -> {});
        JetpackItem.save(upgraded, rejoined.recharge(home, upgraded.charge(), true, false).orElseThrow());
        assertEquals(new Jetpack(GearRarity.UNCOMMON, 78), JetpackStack.load(upgraded.store()).charge());
    }

    @Test
    void scenario47AStackFromBeforeChargingKeepsItsWholeTicksAndCanReturnToFull() {
        var legacy = new JetpackStack();
        legacy.set(JetpackItem.SPENT, 1);
        assertEquals(new Jetpack(GearRarity.COMMON, 1), JetpackStack.load(legacy.store()).charge());
        var siege = new Siege(ZOMBIES);
        var miner = new Participant(new UUID(47, 2), Siege.Dimension.MINING, true, false, notice -> {});
        for (int tick = 0; tick < 2; tick++) {
            JetpackItem.save(legacy, siege.recharge(miner, legacy.charge(), true, false).orElseThrow());
        }
        assertEquals(new Jetpack(GearRarity.COMMON, 0), JetpackStack.load(legacy.store()).charge());
    }
}
