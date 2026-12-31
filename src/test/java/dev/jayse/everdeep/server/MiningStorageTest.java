package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Expeditions;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class MiningStorageTest {
    @Test
    void regionEntitiesAndPointsOfInterestUseDifferentFoldersOnlyForTheMiningDimension() {
        var base = Path.of("save/dimensions/everdeep/mining");
        assertEquals(base, MiningStorage.folder(base, MiningStorage.WORLD, 0));
        var first = MiningStorage.folder(base, MiningStorage.WORLD, 1);
        var second = MiningStorage.folder(base, MiningStorage.WORLD, 2);
        for (var area : new String[] {"region", "entities", "poi", "data"}) {
            assertNotEquals(base.resolve(area), first.resolve(area));
            assertNotEquals(first.resolve(area), second.resolve(area));
            assertEquals(first.resolve(area), MiningStorage.folder(base, MiningStorage.WORLD, 1).resolve(area));
        }
        for (var key : java.util.List.of(Level.OVERWORLD, Level.NETHER, Level.END)) {
            var normal = Path.of("save", key.location().getPath());
            assertEquals(normal, MiningStorage.folder(normal, key, 2));
        }
    }

    @Test
    void restartingRetainsThePhysicalGenerationAndTheLastEntranceBeforeANewPlatformExists() {
        var data = new SiegeData(ZOMBIES);
        var entries = Map.of(new UUID(2, 5), new Cell(-90, 42, -51));
        data.siege().restoreExpeditions(new Expeditions(6, 7, null, entries));
        var loaded = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var state = loaded.siege().expeditions();
        assertEquals(6, state.generation());
        assertEquals(7, state.next());
        assertEquals(entries, state.entrances());
        assertFalse(loaded.siege().canStayInMine(6));
    }

    @Test
    void delayedLoginUsesOneInventoryWithoutSpawningAMountInTheNewMine() {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var id = new UUID(42, 7);
        var player = new CompoundTag();
        var gate = new Cell(0, 80, 0);
        siege.restoreExpeditions(new Expeditions(gate, Map.of(id, new Cell(3, 80, 7))));
        var save = new CompoundTag();
        save.putString("Dimension", "everdeep:mining");
        save.put("RootVehicle", new CompoundTag());
        save.put("Inventory", MiningRecoveryTest.inventory("iron_pickaxe", 1));
        assertSame(save, MiningWorlds.login(save, data, id, player));
        siege.restoreExpeditions(new Expeditions(2, 2, new Cell(0, 80, 0), Map.of()));
        var redirected = MiningWorlds.login(save, data, id, player);
        assertEquals("minecraft:overworld", redirected.getString("Dimension"));
        assertFalse(redirected.contains("RootVehicle"));
        assertEquals(MiningRecoveryTest.inventory("iron_pickaxe", 1), redirected.get("Inventory"));
        assertSame(redirected, MiningWorlds.login(redirected, data, id, player));
        MiningWorlds.entered(player, 2, new Cell(5, 79, 2));
        assertSame(save, MiningWorlds.login(save, data, id, player));
        siege.restoreExpeditions(new Expeditions(2, 3, null, Map.of()));
        assertEquals("minecraft:overworld", MiningWorlds.login(save, data, id, player).getString("Dimension"));
        save.putString("Dimension", "minecraft:the_nether");
        assertSame(save, MiningWorlds.login(save, data, id, player));
    }

    @Test
    void selectedGenerationIsEmptyOnDiskAndReopensItsOwnData() throws IOException {
        var root = Files.createTempDirectory(Path.of("."), "mining-");
        var old = MiningStorage.folder(root, MiningStorage.WORLD, 0);
        var next = MiningStorage.folder(root, MiningStorage.WORLD, 1);
        try {
            Files.writeString(old.resolve("region"), "tunnel and chest");
            Files.writeString(old.resolve("entities"), "dropped items");
            Files.createDirectories(next);
            assertFalse(Files.exists(next.resolve("region")));
            assertFalse(Files.exists(next.resolve("entities")));
            Files.writeString(next.resolve("region"), "gate");
            var reopened = MiningStorage.folder(root, MiningStorage.WORLD, 1);
            assertEquals("gate", Files.readString(reopened.resolve("region")));
            assertEquals("tunnel and chest", Files.readString(old.resolve("region")));
        } finally {
            Files.deleteIfExists(old.resolve("region"));
            Files.deleteIfExists(old.resolve("entities"));
            Files.deleteIfExists(next.resolve("region"));
            Files.deleteIfExists(next);
            Files.deleteIfExists(next.getParent());
            Files.deleteIfExists(root);
        }
    }
}
