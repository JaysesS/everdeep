package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.siege.MiningPortals.Part;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class MiningPortalsTest implements MiningPortals.Site, Expeditions.Travel {
    static final MiningPortals.Site READY = new MiningPortals.Site() {
        public boolean inside(Cell cell) { return true; }
        public boolean matches(Cell cell, Part part) { return true; }
        public boolean place(Cell cell, Part part) { return fail(); }
    };

    private final Siege siege = new Siege(ZOMBIES);
    private final Cell exit = new Cell(4, 100, -7);
    private final Map<Cell, Part> blocks = new HashMap<>();
    private int radius = 10;
    private int writes;
    private boolean blocked;
    private int arrivals;
    private Cell onlyFree;
    private ReturnPoint position;

    @Override public Cell preparePlatform() { return exit; }
    @Override public MiningPortals.Site portals() { return this; }
    @Override public boolean inside(Cell cell) {
        int dx = cell.x() - exit.x();
        int dz = cell.z() - exit.z();
        return -radius <= dx && dx < radius && -radius <= dz && dz < radius;
    }
    @Override public boolean matches(Cell cell, Part part) { return blocks.get(cell) == part; }
    @Override public boolean place(Cell cell, Part part) {
        if (!inside(cell) || blocked) return false;
        writes++;
        blocks.put(cell, part);
        return true;
    }
    @Override public ReturnPoint.Surface surfaceExit(Cell gate) { return fail(); }
    @Override public ReturnPoint.Landing inspect(ReturnPoint point) {
        return new ReturnPoint.Landing(true, 0, true, point.feet().equals(exit)
                || (onlyFree != null && !point.feet().equals(onlyFree)));
    }
    @Override public boolean move(ReturnPoint target) {
        position = target;
        if (target.dimension() == Siege.Dimension.OVERWORLD) return true;
        assertEquals(Siege.Dimension.MINING, target.dimension());
        assertFalse(blocks.containsKey(target.feet()));
        assertFalse(blocks.containsKey(exit));
        assertEquals(6, blocks.values().stream().filter(p -> p == Part.NETHER).count());
        assertEquals(9, blocks.values().stream().filter(p -> p == Part.END).count());
        assertEquals(14, blocks.values().stream().filter(p -> p == Part.OBSIDIAN).count());
        assertEquals(12, blocks.values().stream().filter(p -> p.name().startsWith("EYE_")).count());
        arrivals++;
        return true;
    }

    private Expeditions.Result enter(int player) {
        return siege.useGate(new UUID(1, player), Siege.Dimension.OVERWORLD, new Cell(player, 65, 2), this);
    }

    @Test
    void damagedFramesAndExtinguishedPortalsAreRepairedForBothMinersWithoutAddingCopies() {
        for (int generation = 0; generation <= 2; generation++) {
            if (generation > 0) {
                blocks.clear();
                siege.restoreExpeditions(new Expeditions(generation, generation, exit, Map.of()));
            }
            assertEquals(Expeditions.Result.ENTERED, enter(1));
            var pair = Map.copyOf(blocks);
            var before = writes;
            blocks.remove(new Cell(exit.x() - 4, exit.y() + 3, exit.z()));
            blocks.remove(new Cell(exit.x() + 5, exit.y(), exit.z()));
            blocks.values().removeIf(part -> part == Part.NETHER);
            assertEquals(Expeditions.Result.ENTERED, enter(2));
            assertEquals(pair, blocks);
            assertEquals(before + 8, writes);
            assertTrue(MiningPortals.repair(exit, this));
            assertEquals(before + 8, writes);
        }
        assertEquals(6, arrivals);
    }

    @Test
    void neitherPlayerIsMovedUntilThePairWorks() {
        blocked = true;
        assertEquals(Expeditions.Result.BLOCKED, enter(1));
        assertEquals(Expeditions.Result.BLOCKED, enter(2));
        assertEquals(0, arrivals);
        assertTrue(siege.expeditions().entrances().isEmpty());
        blocked = false;
        assertEquals(Expeditions.Result.ENTERED, enter(1));
    }

    @Test
    void bothPlayersUseBothPermanentDimensionsAndTheSeparateReturnGateAcrossTwoOutcomes() {
        var nether = new Cell(exit.x() - 4, exit.y(), exit.z());
        var end = new Cell(exit.x() + 5, exit.y(), exit.z());
        var vanilla = Map.of(nether, Part.NETHER, end, Part.END);
        var online = List.of(new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {}),
                new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, n -> {}));
        for (int generation = 0; generation <= 2; generation++) {
            assertEquals(generation, siege.expeditions().generation());
            for (int player = 1; player <= 2; player++) {
                for (var portal : List.of(nether, end)) {
                    assertEquals(Expeditions.Result.ENTERED, enter(player));
                    assertEquals(Siege.Dimension.MINING, position.dimension());
                    assertEquals(vanilla.get(portal), blocks.get(portal));
                }
                assertEquals(Expeditions.Result.ENTERED, enter(player));
                assertEquals(Expeditions.Result.RETURNED, siege.useGate(new UUID(1, player),
                        Siege.Dimension.MINING, exit, this));
                assertEquals(new ReturnPoint(Siege.Dimension.OVERWORLD, new Cell(player, 65, 2)), position);
            }
            if (generation == 2) break;
            if (generation == 0) {
                var target = new Siege.Target(new Cell(0, 68, 0), new Cell(0, 67, 0));
                var site = new Siege.Site() {
                    public boolean freeAndSupported(Cell pos) { return true; }
                    public boolean install(List<Cell> parts) { return true; }
                };
                assertEquals(Siege.Placement.PLACED, siege.placeCore(target, Siege.Dimension.OVERWORLD,
                        true, target, site, online));
            }
            assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), online));
            if (generation == 0) {
                var enemies = new ArrayList<UUID>();
                siege.deploy(group -> {
                    enemies.add(new UUID(2, enemies.size()));
                    return enemies.getLast();
                });
                for (var id : enemies) siege.enemyDied(id, online);
                assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
                siege.advanceVote(1200, online, n -> 0);
            } else {
                for (var player : online) siege.defenderDied(player.id());
                assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(online));
                for (var player : online) {
                    assertTrue(siege.returnAfterDefeat(player.id(), null, new Cell(0, 70, 0),
                            this::inspect, () -> null, this::move));
                }
            }
            blocks.clear();
            blocked = true;
            var platform = new MiningPortals.Platform(exit, this);
            assertFalse(siege.renewMine(Set.of(), List.of(), n -> platform));
            assertTrue(siege.expeditions().changing());
            blocked = false;
            assertTrue(siege.renewMine(Set.of(), List.of(), n -> platform));
            assertEquals(41, blocks.size());
        }
    }

    @Test
    void evenACrowdedLandingDoesNotSpawnAnyoneInsideAPortal() {
        for (int x : new int[] {-4, 5}) {
            onlyFree = new Cell(exit.x() + x, exit.y(), exit.z());
            assertEquals(Expeditions.Result.BLOCKED, enter(1));
        }
        assertEquals(0, arrivals);
    }

    @Test
    void onlyTheSelfRestoringFrameIsExcludedFromObsidianDrops() {
        assertTrue(MiningPortals.frame(exit, new Cell(exit.x() - 4, exit.y() + 3, exit.z())));
        assertFalse(MiningPortals.frame(exit, new Cell(exit.x() - 4, exit.y() + 4, exit.z())));
    }

    @Test
    void shrinkingTheWorldBorderMakesIntactButUnreachablePortalsUnavailable() {
        assertEquals(Expeditions.Result.ENTERED, enter(1));
        radius = 3;
        assertEquals(Expeditions.Result.BLOCKED, enter(2));
        assertEquals(1, arrivals);
        assertEquals(41, writes);
        radius = 10;
        assertEquals(Expeditions.Result.ENTERED, enter(2));
        assertEquals(41, writes);
    }

    @Test
    void anInaccessibleEndFrameDoesNotPreventRelightingTheNetherPortalForMinersAlreadyInside() {
        assertEquals(Expeditions.Result.ENTERED, enter(1));
        radius = 5;
        blocks.values().removeIf(part -> part == Part.NETHER);
        assertFalse(MiningPortals.repair(exit, this));
        assertEquals(6, blocks.values().stream().filter(p -> p == Part.NETHER).count());
        assertEquals(Expeditions.Result.BLOCKED, enter(2));
        assertEquals(47, writes);
    }
}
