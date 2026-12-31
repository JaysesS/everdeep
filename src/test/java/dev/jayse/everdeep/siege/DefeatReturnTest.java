package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.siege.ReturnPoint.Landing;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class DefeatReturnTest {
    private static final Landing FREE = new Landing(true, 0, true, false);
    private final UUID player = new UUID(1, 1);
    private final Siege siege = new Siege(ZOMBIES, null, 3, new Siege.History(1, 0), Set.of(player));
    private final Cell shared = new Cell(0, 85, 0);
    private final ArrayList<ReturnPoint> moved = new ArrayList<>();

    @Test
    void theSurfaceOfATiltingDripleafAboveAnOpenDropIsNotAStableLanding() {
        var ground = new Cell(1, 85, 0);
        var sites = Map.of(shared, new Landing(false, 15.0 / 16, true, false), ground, FREE);
        assertTrue(siege.returnAfterDefeat(player, null, shared,
                point -> sites.getOrDefault(point.feet(), Landing.BLOCKED), () -> fail(), moved::add));
        assertEquals(ground, moved.getFirst().feet());
    }

    @Test
    void anUnloadedBoatAtThePersonalSpawnIsSeenBeforeThePlayerIsMoved() {
        var boat = new ReturnPoint(Siege.Dimension.OVERWORLD, new Cell(-4800, 65, 0));
        var loading = new Landing(true, 0, false, false);
        var occupied = new Landing(true, 0, true, true);
        assertFalse(siege.returnAfterDefeat(player, boat, shared, p -> boat.equals(p) ? loading : FREE,
                () -> fail(), moved::add));
        assertTrue(moved.isEmpty());
        assertTrue(siege.pendingReturns().contains(player));
        assertTrue(siege.returnAfterDefeat(player, boat, shared, p -> boat.equals(p) ? occupied : FREE,
                () -> fail(), moved::add));
        assertEquals(new ReturnPoint(Siege.Dimension.OVERWORLD, shared), moved.getFirst());
        assertTrue(siege.pendingReturns().isEmpty());
    }

    @Test
    void evenTheFallbackPlatformMustBeFreeBeforeTeleporting() {
        var platform = new ReturnPoint(Siege.Dimension.OVERWORLD, new Cell(13, 112, 0));
        var occupied = new Landing(true, 0, true, true);
        assertFalse(siege.returnAfterDefeat(player, null, shared, p -> occupied, () -> platform, moved::add));
        assertTrue(moved.isEmpty());
        assertTrue(siege.pendingReturns().contains(player));
    }
}
