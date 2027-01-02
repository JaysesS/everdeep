package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ResetBaseTest {
    private static final ReturnPoint.Landing FREE = new ReturnPoint.Landing(true, 0, true, false);
    private final Cell core = new Cell(10, 70, 20);
    private final Cell fort = new Cell(15, 71, 22);
    private final Cell launcher = new Cell(11, 74, 24);
    private final Cell bridge = new Cell(200, 75, 18);
    private final Cell home = new Cell(170, 71, 24);
    private final Cell stock = new Cell(171, 71, 24);
    private final Cell cave = new Cell(10, 50, 20);
    private final UUID one = new UUID(1, 0);
    private final UUID two = new UUID(2, 0);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant> online = List.of(
            new Participant(one, Siege.Dimension.OVERWORLD, true, false, left::add),
            new Participant(two, Siege.Dimension.MINING, true, false, right::add));

    private Siege battle() {
        var wave = new Wave(8, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.SOUTH)));
        var waveRewards = new WaveRewards(Map.of(WaveRewards.Bonus.HEART, 1), WaveRewards.Bonus.HEART, Map.of());
        var assets = new BaseAssets(120 + 80, Set.of("minecraft:iron_ingot"), Map.of(bridge, "bridge"));
        var saved = new Siege.View(core, 800, wave, 0, Siege.Stage.BATTLE, Set.of(one, two), Set.of(), 0,
                Map.of(), waveRewards, assets);
        return new Siege(ZOMBIES, saved, 9);
    }

    @Test
    void aDefeatClearsOnlyThisBaseAndANewCoreStartsAtWaveOne() {
        var siege = battle();
        var status = siege.view().orElseThrow();
        var world = new HashMap<>(Map.of(fort, "wall", launcher, "launcher", bridge, "bridge",
                home, "house", stock, "chest", cave, "stone"));
        var players = new Construction();
        for (var pos : List.of(fort, launcher, home, stock)) players.placed(pos, world.get(pos));
        var ground = new ArrayList<>(List.of(fort, launcher, home));
        assertEquals(200, status.assets().coins());
        assertFalse(status.assets().shop().isEmpty());
        siege.defenderDied(one);
        siege.defenderDied(two);
        var outcome = siege.finishBattle(online, world::remove, origin -> {
            players.demolish(origin, new Construction.Demolition() {
                @Override public String block(Cell part) { return world.get(part); }
                @Override public Cell chestPartner(Cell part) { return null; }
                @Override public void makeSingle(Cell part) { fail(); }
                @Override public Cell extendedHead(Cell part) { return null; }
                @Override public void discardStorage(Cell part) {}
                @Override public void removeWithoutDrops(Cell part) { world.remove(part); }
            });
            status.assets().removeWorks(world::get, world::remove);
            ground.removeIf(item -> Construction.inside(origin, Siege.Dimension.OVERWORLD,
                    item.x() + 0.5, item.y(), item.z() + 0.5));
        });
        assertEquals(Siege.Outcome.DEFEAT, outcome);
        assertEquals(List.of(home), ground);
        assertEquals(Map.of(home, "house", stock, "chest", cave, "stone"), world);
        assertEquals(BaseAssets.EMPTY, left.getLast().view().assets());
        assertEquals(WaveRewards.NONE, left.getLast().view().rewards());
        assertEquals(left, right);
        assertEquals(1, siege.history().defeats());
        assertEquals(7, siege.history().bestClearedWave());
        assertTrue(siege.view().isEmpty());
        assertFalse(siege.advance(100000, online));
        assertFalse(siege.deploy(group -> fail("No invasion without a core")));
        var site = new Siege.Site() {
            @Override public boolean freeAndSupported(Cell part) { return !world.containsKey(part); }
            @Override public boolean install(List<Cell> parts) {
                parts.forEach(part -> world.put(part, "core"));
                return true;
            }
        };
        var target = new Siege.Target(new Cell(60, 71, 28), new Cell(60, 70, 28));
        TestWaves.finishRewards(siege, online);
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target, site, online));
        var next = siege.view().orElseThrow();
        assertEquals(1, next.wave().number());
        assertEquals(Siege.Stage.PREPARATION, next.stage());
        assertEquals(BaseAssets.EMPTY, next.assets());
        assertEquals(200, siege.history().lastEarned());
        assertEquals(WaveRewards.NONE, next.rewards());
        assertEquals(1, siege.history().defeats());
        assertEquals(next, left.getLast().view());
        assertEquals(left, right);
    }

    @Test
    void aFormerDefenderWhoMissedTheLastBattleCannotKeepTemporaryHearts() {
        var siege = battle();
        var earlier = new Participant(new UUID(3, 0), Siege.Dimension.OVERWORLD, true, true, right::add);
        siege.defenderDied(one);
        siege.defenderDied(two);
        siege.finishBattle(List.of(earlier));
        assertEquals(Siege.Stage.DEFEAT, right.getLast().view().stage());
        assertEquals(0, siege.applyHearts(earlier.id(), 20, 2, 2, true).orElseThrow().extra());
        assertFalse(siege.pendingReturns().contains(earlier.id()));
    }

    @Test
    void heartsExpireEvenWhenTheirOwnerWasOfflineForTheLastBattleAndReturnsAfterANewStart() {
        var old = battle();
        var away = new UUID(3, 0);
        int earned = old.history().defeats();
        assertFalse(old.clearPreviousHearts(earned));
        old.defenderDied(one);
        old.defenderDied(two);
        old.finishBattle(online);
        assertFalse(old.pendingReturns().contains(away));
        var after = new Siege(ZOMBIES, null, old.battleId(), old.history(), old.pendingReturns());
        for (var defender : online) {
            assertTrue(after.returnAfterDefeat(defender.id(), null, home, p -> FREE, () -> fail(), p -> true));
        }
        var target = new Siege.Target(core, cave);
        var site = new Siege.Site() {
            @Override public boolean freeAndSupported(Cell part) { return true; }
            @Override public boolean install(List<Cell> parts) { return true; }
        };
        after.placeCore(target, Siege.Dimension.OVERWORLD, true, target, site, online);
        after.advance(after.view().orElseThrow().ticksLeft(), online);
        assertEquals(Siege.Stage.BATTLE, after.view().orElseThrow().stage());
        assertTrue(after.clearPreviousHearts(earned));
        assertFalse(after.clearPreviousHearts(after.history().defeats()));
    }

    @Test
    void aPendingTransferCannotHealAgainOnASecondLoginInTheNewSiege() {
        var v = battle().view().orElseThrow();
        var prep = new Siege.View(core, 1000, v.wave(), 900, Siege.Stage.PREPARATION, Set.of(), Set.of(), 0,
                Map.of(), v.rewards(), BaseAssets.EMPTY);
        var after = new Siege(ZOMBIES, prep, 9, new Siege.History(1, 7), Set.of(one));
        // The player joined this siege before the outstanding transfer was recovered.
        after.restoreInventoryLosses(Set.of(one), Map.of(), Map.of());
        double hp = 10;
        double equipped = 0;
        int issued = 0;
        for (int login = 0; login < 2; login++) {
            if (after.clearPreviousHearts(issued)) equipped = 0;
            var update = after.applyHearts(one, hp, equipped, equipped, true);
            if (update.isPresent()) {
                hp = update.get().health();
                equipped = update.get().extra();
                issued = after.history().defeats();
            }
            assertEquals(10 + v.rewards().extraHealth(), hp);
            assertEquals(v.rewards().extraHealth(), equipped);
            assertTrue(after.pendingReturns().contains(one));
        }
    }

    @Test
    void aFailedTeleportCannotSpendTheOnlyReturnOrSendAnyoneOutsideTheTeam() {
        var siege = battle();
        siege.defenderDied(one);
        siege.defenderDied(two);
        siege.finishBattle(online);
        assertFalse(siege.returnAfterDefeat(one, null, home, p -> FREE, () -> fail(), point -> false));
        assertFalse(siege.returnAfterDefeat(new UUID(3, 0), null, home, p -> FREE, () -> fail(), point -> fail()));
        assertEquals(Set.of(one, two), siege.pendingReturns());
        assertTrue(siege.returnAfterDefeat(one, null, home, p -> FREE, () -> fail(), point -> true));
        assertEquals(Set.of(two), siege.pendingReturns());
    }

    @Test
    void playerReplacementsOfBuilderWorksArePreserved() {
        var previous = battle().view().orElseThrow().assets();
        var blocks = new HashMap<>(Map.of(bridge, "house"));
        previous.removeWorks(blocks::get, blocks::remove);
        assertEquals(Map.of(bridge, "house"), blocks);
    }

    @Test
    void cleanupUsesItemCoordinatesAndNeverRemovesOtherDimensions() {
        double boundary = core.x() + 0.5 + Siege.BASE_RADIUS;
        assertTrue(Construction.inside(core, Siege.Dimension.OVERWORLD, boundary, 70.5, 20.5));
        assertFalse(Construction.inside(core, Siege.Dimension.OVERWORLD, boundary + 0.01, 70.5, 20.5));
        assertFalse(Construction.inside(core, Siege.Dimension.OVERWORLD, boundary, 71, 20.5));
        assertFalse(Construction.inside(core, Siege.Dimension.MINING, 10.5, 70.5, 20.5));
    }

    @Test
    void theDestroyedBedAndTheMiningWorldFallBackToSafeSharedSpawn() {
        var siege = battle();
        siege.defenderDied(one);
        siege.defenderDied(two);
        siege.finishBattle(online);
        var shared = new Cell(0, 65, 0);
        var landing = new Cell(-2, 65, 1);
        var safe = new ReturnPoint(Siege.Dimension.OVERWORLD, landing);
        var missingBed = new ReturnPoint(Siege.Dimension.OVERWORLD, fort);
        var mine = new ReturnPoint(Siege.Dimension.MINING, stock);
        var received = new ArrayList<ReturnPoint>();
        for (var player : online) {
            var personal = player.id().equals(one) ? missingBed : mine;
            assertTrue(siege.returnAfterDefeat(player.id(), personal, shared, point -> point.equals(safe) || point.equals(mine) ? FREE : ReturnPoint.Landing.BLOCKED,
                    () -> fail("No platform needed"), received::add));
            assertFalse(siege.returnAfterDefeat(player.id(), personal, shared, point -> FREE,
                    () -> fail("Already returned"), received::add));
        }
        assertEquals(List.of(safe, safe), received);
        assertTrue(siege.pendingReturns().isEmpty());
    }

    @Test
    void personalSpawnSurvivesAndBlockedSharedSpawnCanUseAPlatform() {
        var siege = battle();
        siege.defenderDied(one);
        siege.defenderDied(two);
        siege.finishBattle(online);
        var personal = new ReturnPoint(Siege.Dimension.NETHER, home);
        var platform = new ReturnPoint(Siege.Dimension.OVERWORLD, new Cell(13, 110, 0));
        var received = new ArrayList<ReturnPoint>();
        assertTrue(siege.returnAfterDefeat(one, personal, core, point -> FREE, () -> fail(), received::add));
        assertFalse(siege.returnAfterDefeat(two, null, core, point -> ReturnPoint.Landing.BLOCKED, () -> null, received::add));
        assertTrue(siege.pendingReturns().contains(two));
        assertTrue(siege.returnAfterDefeat(two, null, core, point -> point.equals(platform) ? FREE : ReturnPoint.Landing.BLOCKED, () -> platform, received::add));
        assertEquals(List.of(personal, platform), received);
    }
}
