package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.siege.DrillRelocation.Installation;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

public abstract class TestDrillSite implements DrillRelocation.Site {
    protected final Cell core = new Cell(-4, 70, 10);
    protected final Cell exit = new Cell(0, 100, 0);
    protected final Cell first = new Cell(25, 30, -8);
    protected final Cell second = new Cell(-22, 18, 19);
    protected final List<Participant.Notice> left = new ArrayList<>();
    protected final List<Participant.Notice> right = new ArrayList<>();
    protected final List<Participant> team = List.of(
            new Participant(new UUID(49, 1), OVERWORLD, true, false, left::add),
            new Participant(new UUID(49, 2), OVERWORLD, true, false, right::add));
    private final Wave wave = new Wave(1, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
    protected Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));

    protected void install(Cell pos, GearRarity rarity) {
        assertTrue(siege.installDrill(MINING, pos, rarity, () -> true));
        assertEquals(2, siege.fuelDrill(pos, 2));
    }

    protected void win() {
        win(() -> {});
    }

    void win(Runnable duringBattle) {
        long battle = siege.battleId();
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var enemy = new UUID(49, 3);
        assertTrue(siege.deploy(group -> enemy));
        duringBattle.run();
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(battle, team, part -> fail(), center -> fail()));
        assertTrue(siege.expeditions().changing());
    }

    protected final Set<Cell> placed = new HashSet<>();
    protected Cell interrupted;
    protected int writes;
    protected int plans;
    protected BiPredicate<Integer, Integer> supported = (x, z) -> true;
    private BiPredicate<Integer, Integer> lastTerrain = supported;
    private final Set<Cell> sampledColumns = new HashSet<>();
    protected boolean loading;
    int inspected;

    protected DrillRelocation.Bounds bounds = new DrillRelocation.Bounds(-100, 100, -100, 100);

    @Override public DrillRelocation.Bounds bounds() { return bounds; }

    @Override public DrillRelocation.Surface surface(int x, int z) {
        inspected++;
        if (loading) return DrillRelocation.Unavailable.LOADING;
        sampledColumns.add(new Cell(x, 0, z));
        return currentSurface(x, z);
    }

    void terrainChanged(int x, int z) {
        siege.miningColumnChanged(x, z, () -> currentSurface(x, z));
    }

    private DrillRelocation.Surface currentSurface(int x, int z) {
        if (!supported.test(x, z)) return DrillRelocation.Unavailable.BLOCKED;
        var top = new Cell(x, x < 0 ? 72 : 80, z);
        if (placed.contains(top)) top = new Cell(x, top.y() + 1, z);
        return new DrillRelocation.Place(top);
    }

    @Override public void checkpoint(boolean revised) {
        assertEquals(plans > 0, revised);
        if (plans++ == 0) assertTrue(placed.isEmpty());
        assertTrue(siege.installedDrills().containsAll(placed));
    }

    @Override public Installation ensureDrill(Cell target) {
        assertTrue(plans > 0);
        if (target.equals(interrupted)) return Installation.WAITING;
        if (!bounds.contains(target.x(), target.z()) || !supported.test(target.x(), target.z())) {
            if (placed.contains(target) && !clearDrill(target)) return Installation.REMOVAL_REFUSED;
            return Installation.UNSUITABLE;
        }
        if (placed.add(target)) writes++;
        return Installation.INSTALLED;
    }

    @Override public boolean clearDrill(Cell target) {
        placed.remove(target);
        return true;
    }

    protected boolean renew() {
        // Model the block change events of a terrain edit in already sampled columns.
        if (lastTerrain != supported) {
            for (var column : sampledColumns) {
                int x = column.x();
                int z = column.z();
                if (lastTerrain.test(x, z) != supported.test(x, z)) terrainChanged(x, z);
            }
            lastTerrain = supported;
        }
        return siege.renewMine(Set.of(), List.of(), next -> {
            var gate = siege.expeditions().planPlatform(() -> exit, () -> {});
            return new MiningPortals.Platform(gate, MiningPortalsTest.READY, this);
        });
    }
}
