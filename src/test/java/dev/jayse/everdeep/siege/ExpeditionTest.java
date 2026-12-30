package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static org.junit.jupiter.api.Assertions.*;

class ExpeditionTest {
    private final Cell firstGate = new Cell(-30, 70, 100);
    private final Cell secondGate = new Cell(80, 67, 5);
    private final Cell exit = new Cell(0, 79, 0);
    private final Cell ore = new Cell(20, 17, -7);
    private final Map<Cell, String> mine = new HashMap<>(Map.of(ore, "iron"));
    private final Siege siege = new Siege();
    private int platforms;

    private final class Miner implements Expeditions.Travel {
        final UUID id;
        ReturnPoint spawn;
        ReturnPoint position;
        final Map<String, String> carried = new HashMap<>(Map.of("head", "helmet", "bag", "coal"));
        Set<Cell> blocked = Set.of();
        boolean loaded = true;
        boolean cancelled;
        ReturnPoint backup;
        boolean buried;
        Runnable duringInspection = () -> {};

        Miner(int number, Cell entry) {
            id = new UUID(1, number);
            spawn = new ReturnPoint(OVERWORLD, entry);
            position = new ReturnPoint(OVERWORLD, entry);
        }

        @Override public MiningPortals.Site portals() { return MiningPortalsTest.READY; }
        @Override public Cell preparePlatform() {
            platforms++;
            mine.put(exit, "return_gate");
            return exit;
        }

        @Override public ReturnPoint.Surface surfaceExit(Cell entrance) {
            return new ReturnPoint.Surface(backup, !loaded);
        }

        @Override public ReturnPoint.Landing inspect(ReturnPoint point) {
            duringInspection.run();
            return new ReturnPoint.Landing(true, 0, loaded, (buried && !point.equals(backup))
                    || blocked.contains(point.feet()) || point.feet().equals(exit));
        }

        @Override public boolean move(ReturnPoint target) {
            if (cancelled) return false;
            position = target;
            return true;
        }

        Expeditions.Result activate(Cell gate) {
            return siege.useGate(id, position.dimension(), gate, this);
        }

        void setSpawnHere() {
            if (Siege.canSetSpawn(position.dimension())) spawn = position;
        }

        String block(Cell pos) {
            assertEquals(MINING, position.dimension());
            return mine.get(pos);
        }
    }

    @Test
    void twoGatesReachOneMineAndReturnTheSamePlayersToTheirOwnEntrances() {
        var first = new Miner(1, firstGate);
        var second = new Miner(2, secondGate);
        first.spawn = null;
        second.spawn = null;
        first.setSpawnHere();
        second.setSpawnHere();
        assertEquals(first.position, first.spawn);
        assertEquals(second.position, second.spawn);
        visitTogether(first, second, ore);
        assertTrue(siege.view().isEmpty());
        var target = new Siege.Target(new Cell(0, 70, 0), new Cell(0, 69, 0));
        var site = new Siege.Site() {
            @Override public boolean freeAndSupported(Cell part) { return true; }
            @Override public boolean install(List<Cell> parts) { return true; }
        };
        var team = List.of(new Participant(first.id, OVERWORLD, true, false, n -> {}),
                new Participant(second.id, OVERWORLD, true, false, n -> {}));
        siege.placeCore(target, OVERWORLD, true, target, site, team);
        var otherOre = new Cell(20, 16, -7);
        mine.put(otherOre, "iron");
        first.carried.remove("hand");
        visitTogether(first, second, otherOre);
        assertFalse(mine.containsKey(ore));
        assertEquals(Siege.Stage.PREPARATION, siege.view().orElseThrow().stage());
    }

    private void visitTogether(Miner first, Miner second, Cell deposit) {
        assertEquals(Expeditions.Result.ENTERED, first.activate(firstGate));
        second.blocked = Set.of(first.position.feet());
        assertEquals(Expeditions.Result.ENTERED, second.activate(secondGate));
        assertEquals(1, platforms);
        assertNotEquals(first.position, second.position);
        assertEquals("return_gate", first.block(exit));
        assertEquals("return_gate", second.block(exit));
        first.setSpawnHere();
        second.setSpawnHere();
        assertEquals("iron", first.block(deposit));
        first.carried.put("hand", mine.remove(deposit));
        assertNull(second.block(deposit));
        assertEquals(Expeditions.Result.RETURNED, second.activate(exit));
        assertEquals(new ReturnPoint(OVERWORLD, secondGate), second.position);
        assertEquals(MINING, first.position.dimension());
        assertEquals(Expeditions.Result.RETURNED, first.activate(exit));
        assertEquals(new ReturnPoint(OVERWORLD, firstGate), first.position);
        assertEquals(Map.of("head", "helmet", "bag", "coal", "hand", "iron"), first.carried);
        assertEquals(Map.of("head", "helmet", "bag", "coal"), second.carried);
        assertEquals(new ReturnPoint(OVERWORLD, firstGate), first.spawn);
        assertEquals(new ReturnPoint(OVERWORLD, secondGate), second.spawn);
    }

    @Test
    void loadingDoesNotCreateMultiplePlatformsOrLoseTheReturnWhenTeleportIsCancelled() {
        var miner = new Miner(1, firstGate);
        miner.loaded = false;
        assertEquals(Expeditions.Result.LOADING, miner.activate(firstGate));
        assertTrue(siege.expeditions().entrances().isEmpty());
        assertEquals(OVERWORLD, miner.position.dimension());
        miner.loaded = true;
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        miner.cancelled = true;
        assertEquals(Expeditions.Result.BLOCKED, miner.activate(exit));
        assertEquals(MINING, miner.position.dimension());
        miner.cancelled = false;
        assertEquals(Expeditions.Result.RETURNED, miner.activate(exit));
        assertEquals(1, platforms);
        assertTrue(siege.expeditions().entrances().isEmpty());
    }

    @Test
    void aChangeOfGenerationDuringInspectionCancelsTheRequest() {
        var miner = new Miner(1, firstGate);
        miner.duringInspection = () -> siege.restoreExpeditions(new Expeditions(null, Map.of()));
        assertEquals(Expeditions.Result.CLOSED, miner.activate(firstGate));
        assertEquals(OVERWORLD, miner.position.dimension());
        assertTrue(siege.expeditions().entrances().isEmpty());
    }

    @Test
    void whenTheEntireEntranceIsBuriedTheSurfaceFallbackIsCheckedBeforeReturn() {
        var miner = new Miner(1, firstGate);
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        miner.buried = true;
        miner.loaded = false;
        assertEquals(Expeditions.Result.LOADING, miner.activate(exit));
        assertEquals(MINING, miner.position.dimension());
        assertEquals(firstGate, siege.expeditions().entrances().get(miner.id));
        miner.loaded = true;
        assertEquals(Expeditions.Result.BLOCKED, miner.activate(exit));
        miner.backup = new ReturnPoint(OVERWORLD, new Cell(-30, 110, 100));
        miner.blocked = Set.of(miner.backup.feet());
        assertEquals(Expeditions.Result.BLOCKED, miner.activate(exit));
        assertEquals(MINING, miner.position.dimension());
        miner.blocked = Set.of();
        assertEquals(Expeditions.Result.RETURNED, miner.activate(exit));
        assertEquals(miner.backup, miner.position);
    }

    @Test
    void duringPreparationReturnUsesTheNearestSafeSpaceAndCannotReopenDuringBattle() {
        var miner = new Miner(1, firstGate);
        var defender = new Participant(miner.id, OVERWORLD, true, false, notice -> {});
        var target = new Siege.Target(new Cell(0, 70, 0), new Cell(0, 69, 0));
        var site = new Siege.Site() {
            @Override public boolean freeAndSupported(Cell part) { return true; }
            @Override public boolean install(List<Cell> parts) { return true; }
        };
        siege.placeCore(target, OVERWORLD, true, target, site, List.of(defender));
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        miner.blocked = Set.of(firstGate);
        assertEquals(Expeditions.Result.RETURNED, miner.activate(exit));
        assertEquals(OVERWORLD, miner.position.dimension());
        assertNotEquals(firstGate, miner.position.feet());
        siege.advance(siege.view().orElseThrow().ticksLeft(), List.of(defender));
        assertEquals(Expeditions.Result.CLOSED, miner.activate(firstGate));
        assertEquals(1, platforms);
    }
}
