package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DefeatReturnTest {
    @Test
    void theSurfaceOfATiltingDripleafAboveAnOpenDropIsNotAStableLanding() {
        var siege = new Siege(null, 3, new Siege.History(1, 0), Set.of(new UUID(1, 1)));
        var shared = new Cell(0, 85, 0);
        var ground = new Cell(1, 85, 0);
        var moved = new ArrayList<ReturnPoint>();
        assertTrue(siege.returnAfterDefeat(new UUID(1, 1), null, shared,
                point -> point.feet().equals(shared) ? DefeatReturn.firmFloor(false, 15.0 / 16)
                        : point.feet().equals(ground) && DefeatReturn.firmFloor(true, 0),
                () -> fail(), moved::add));
        assertEquals(ground, moved.getFirst().feet());
    }

    @Test
    void anUnloadedBoatAtThePersonalSpawnIsSeenBeforeThePlayerIsMoved() {
        var player = new UUID(1, 1);
        var siege = new Siege(null, 3, new Siege.History(1, 0), Set.of(player));
        var boat = new ReturnPoint(Siege.Dimension.OVERWORLD, new Cell(-4800, 65, 0));
        var shared = new Cell(5, 65, 10);
        var moved = new ArrayList<ReturnPoint>();
        var requested = new AtomicBoolean();
        assertFalse(siege.returnAfterDefeat(player, boat, shared, p -> true, () -> fail(),
                p -> DefeatReturn.ready(SiegeData.pos(p.feet()), (x, z) -> false,
                        () -> requested.set(true)) && moved.add(p)));
        assertTrue(requested.get());
        assertTrue(moved.isEmpty());
        assertTrue(siege.pendingReturns().contains(player));
        assertTrue(siege.returnAfterDefeat(player, boat, shared, p -> !boat.equals(p), () -> fail(),
                p -> DefeatReturn.ready(SiegeData.pos(p.feet()), (x, z) -> true, () -> fail()) && moved.add(p)));
        assertEquals(new ReturnPoint(Siege.Dimension.OVERWORLD, shared), moved.getFirst());
        assertTrue(siege.pendingReturns().isEmpty());
    }
}
