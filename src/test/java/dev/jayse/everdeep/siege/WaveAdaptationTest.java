package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Wave.Enemy.*;
import static org.junit.jupiter.api.Assertions.*;

class WaveAdaptationTest {
    private final Cell core = new Cell(-16, 70, 0);
    private final Siege.Target target = new Siege.Target(core, new Cell(core.x(), core.y() - 1, core.z()));
    private final Map<Cell, Wave.Lava> surface = new HashMap<>();
    private final List<Wave> announced = new ArrayList<>();
    private final List<Participant> team = List.of(new Participant(new UUID(5, 1), Siege.Dimension.OVERWORLD,
            true, false, notice -> announced.add(notice.view().wave())));
    private final List<Cell> installed = new ArrayList<>();
    private final Siege.Site site = new Siege.Site() {
        public boolean freeAndSupported(Cell part) { return true; }
        public boolean install(List<Cell> parts) { return installed.addAll(parts); }
    };

    private int dryWeight() {
        var dry = new AtomicInteger();
        Wave.announce(1, team.size(), core, TestWaves.onFlatGround(n -> { dry.set(n); return 0; }));
        return dry.get();
    }

    private Siege.Placement place(Siege siege) {
        return siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target, site, team);
    }

    @ParameterizedTest
    @CsvSource({"0,-48,NORTH", "0,48,SOUTH", "-48,0,WEST", "48,0,EAST", "24,-40,NORTH", "-30,-30,NORTH"})
    void twoSourcesConnectedByFlowAcrossTheActualPortalPathIncreaseTheWeight(int x, int z, Wave.From from) {
        int acrossX = Math.abs(z) >= Math.abs(x) ? 1 : 0;
        int acrossZ = 1 - acrossX;
        var ledge = new Cell(core.x() + x, core.y(), core.z() + z);
        for (int step = -1; step <= 1; step++) {
            var column = new Cell(core.x() + x / 2 + step * acrossX, core.y(), core.z() + z / 2 + step * acrossZ);
            surface.put(column, new Wave.Lava(68, step != 0));
        }
        int dry = dryWeight();
        var planner = new Wave.Planner(n -> n > dry ? n - 1 : 0,
                p -> p.equals(ledge) ? p : null, (cx, cz) -> true, surface::get);
        assertEquals(Siege.Placement.PLACED, place(new Siege(planner)));
        var wave = announced.getFirst();
        assertEquals(ledge, wave.portal());
        assertEquals(List.of(new Wave.Group(FIRE_ZOMBIE, wave.count(), from)), wave.groups());
    }

    @ParameterizedTest
    @CsvSource({"14,1,-2,1", "1,-1,-2,1", "14,0,-1,1", "15,1,-2,0", "14,1,-2,2", "1,-1,-2,2"})
    void unrelatedUnloadedChunksDoNotDelayAConclusiveChoice(int x, int missingX, int missingZ, int sourceDistance) {
        var center = new Cell(x, 70, 0);
        var preview = new Siege.Target(center, new Cell(x, 69, 0));
        var north = new Cell(x, 70, -48);
        surface.put(new Cell(x, 70, -18), new Wave.Lava(68, true));
        if (sourceDistance > 0) {
            int direction = x >= 14 ? -1 : 1;
            surface.put(new Cell(x - direction, 70, -18), new Wave.Lava(68, false));
            for (int step = 1; step <= sourceDistance; step++) {
                surface.put(new Cell(x + step * direction, 70, -18), new Wave.Lava(68, step == sourceDistance));
            }
        }
        int dry = dryWeight();
        var planner = new Wave.Planner(n -> n > dry ? n - 1 : 0, p -> p.equals(north) ? p : null,
                (cx, cz) -> cx != missingX || cz != missingZ, p -> {
                    if ((p.x() >> 4) == missingX && (p.z() >> 4) == missingZ) fail("unloaded terrain");
                    return surface.get(p);
                });
        var siege = new Siege(planner);
        assertEquals(Siege.Placement.PLACED, siege.placeCore(preview, Siege.Dimension.OVERWORLD, true, preview, site, team));
        assertEquals(sourceDistance > 0 ? FIRE_ZOMBIE : ZOMBIE, announced.getFirst().groups().getFirst().enemy());
    }

    @ParameterizedTest
    @ValueSource(ints = {-16, -17})
    void anUnloadedMiddleOrEdgeDelaysInspectionAndPlacementUntilRetry(int missingX) {
        var north = new Cell(core.x(), core.y(), -48);
        var ready = new AtomicBoolean();
        int dry = dryWeight();
        for (int x = -17; x <= -15; x++) surface.put(new Cell(x, core.y(), -18), new Wave.Lava(68, true));
        var planner = new Wave.Planner(n -> {
            assertTrue(ready.get());
            return n > dry ? n - 1 : 0;
        }, p -> p.equals(north) ? p : null,
                (x, z) -> ready.get() || x != (missingX >> 4) || z != -2, p -> {
                    if ((p.z() >> 4) == -2 && (p.x() >> 4) == (missingX >> 4)) assertTrue(ready.get());
                    return surface.get(p);
                });
        var siege = new Siege(planner);
        assertEquals(Siege.Placement.LOADING, place(siege));
        assertTrue(installed.isEmpty());
        assertTrue(announced.isEmpty());
        ready.set(true);
        assertEquals(Siege.Placement.PLACED, place(siege));
        assertEquals(FIRE_ZOMBIE, announced.getFirst().groups().getFirst().enemy());
    }
}
