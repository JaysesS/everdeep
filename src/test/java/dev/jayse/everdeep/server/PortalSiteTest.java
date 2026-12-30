package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.MiningPortals;
import dev.jayse.everdeep.siege.MiningPortals.Part;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PortalSiteTest {
    @Test
    void activatedBlocksLeadToTheSameSavedBuildingsAsVanillaPortalsAcrossGenerations() {
        var exit = new Cell(0, 70, 0);
        var nether = new Cell(-4, 70, 0);
        var end = new Cell(5, 70, 0);
        var vanilla = Map.of("minecraft:nether_portal", Level.NETHER, "minecraft:end_portal", Level.END);
        var saves = new HashMap<Path, Map<Cell, String>>();
        var root = Path.of("world");
        saves.put(root.resolve("DIM-1"), Map.of(exit, "fort"));
        saves.put(root.resolve("DIM1"), Map.of(exit, "bridge"));
        for (long generation = 0; generation <= 2; generation++) {
            var mine = MiningStorage.folder(root.resolve("mining"), MiningStorage.WORLD, generation);
            var blocks = saves.computeIfAbsent(mine, path -> new HashMap<>());
            assertTrue(blocks.isEmpty());
            assertTrue(MiningPortals.repair(exit, new MiningPortals.Site() {
                public boolean inside(Cell cell) { return true; }
                public boolean matches(Cell cell, Part part) {
                    return PortalSite.blockKey(part).location().toString().equals(blocks.get(cell));
                }
                public boolean place(Cell cell, Part part) {
                    blocks.put(cell, PortalSite.blockKey(part).location().toString());
                    return true;
                }
            }));
            for (var portal : java.util.List.of(nether, end)) {
                var dimension = vanilla.get(blocks.get(portal));
                assertNotNull(dimension);
                var path = root.resolve(dimension == Level.NETHER ? "DIM-1" : "DIM1");
                var actual = MiningStorage.folder(path, dimension, generation);
                assertEquals(portal.equals(nether) ? "fort" : "bridge", saves.get(actual).get(exit));
            }
        }
    }
}
