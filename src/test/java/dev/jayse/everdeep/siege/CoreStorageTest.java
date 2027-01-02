package dev.jayse.everdeep.siege;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntUnaryOperator;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class CoreStorageTest {
    private static final String ORE = "minecraft:raw_iron";
    private static final String STONE = "minecraft:cobblestone";
    private final Cell core = new Cell(3, 64, -12);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant first = new Participant(new UUID(0, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant second = new Participant(new UUID(0, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final List<Participant> online = List.of(first, second);
    private final UUID a = new UUID(1, 1);
    private final UUID b = new UUID(1, 2);
    private final Siege siege = new Siege(ZOMBIES, new Siege.View(core, 500, Wave.announce(2, 2, core, ZOMBIES), 60,
            Siege.Stage.PREPARATION, Set.of(), Set.of(), 0, Map.of(), WaveRewards.NONE,
            new BaseAssets(20, Set.of(), Map.of())));

    private void checkStock(String item, long count) {
        var expected = count == 0 ? Map.of() : Map.of(item, BigInteger.valueOf(count));
        assertEquals(expected, siege.view().orElseThrow().assets().stock());
        assertEquals(expected, left.getLast().view().assets().stock());
        assertEquals(left.getLast(), right.getLast());
        assertEquals(20, right.getLast().view().assets().coins());
    }

    @Test
    void twoDrillsAndTwoPlayersShareOneStockWithoutChargingTheTreasury() {
        assertTrue(siege.deliver(ORE, 3, online));
        assertTrue(siege.deliver(ORE, 5, online));
        checkStock(ORE, 8);
        assertTrue(siege.openStorage(first, core, a));
        assertTrue(siege.openStorage(second, new Cell(2, 64, -13), b));
        var received = new ArrayList<Integer>();
        assertEquals(8, siege.withdraw(first.id(), a, 0, ORE, n -> { received.add(n); return n; }, online));
        assertEquals(0, siege.withdraw(second.id(), b, 0, ORE, n -> fail(), online));
        assertEquals(List.of(8), received);
        checkStock(ORE, 0);
        siege.deliver(STONE, 100, online);
        assertEquals(64, siege.withdraw(first.id(), a, 1, STONE, IntUnaryOperator.identity(), online));
        checkStock(STONE, 36);
        assertEquals(36, siege.withdraw(second.id(), b, 1, STONE, IntUnaryOperator.identity(), online));
        checkStock(STONE, 0);
    }

    @Test
    void repeatedRequestsDoNotTakeAnotherBatchOrTargetAnotherRow() {
        siege.deliver(STONE, 3630, online);
        siege.openStorage(first, core, a);
        assertEquals(64, siege.withdraw(first.id(), a, 0, STONE, n -> n, online));
        assertEquals(0, siege.withdraw(first.id(), a, 0, STONE, n -> fail(), online));
        checkStock(STONE, 3566);
        siege.deliver(ORE, 8, online);
        for (int batch = 1; batch < 56; batch++) {
            assertEquals(64, siege.withdraw(first.id(), a, batch, STONE, n -> n, online));
            assertEquals(left.getLast(), right.getLast());
        }
        assertEquals(46, siege.withdraw(first.id(), a, 56, STONE, n -> n, online));
        checkStock(ORE, 8);
        siege.deliver(ORE, 56, online);
        assertEquals(64, siege.withdraw(first.id(), a, 57, ORE, n -> n, online));
        checkStock(ORE, 0);
    }

    @Test
    void aFullInventoryAndPartialSpaceLeaveTheRemainderInTheCore() {
        siege.deliver(ORE, 77, online);
        siege.openStorage(first, core, a);
        assertEquals(0, siege.withdraw(first.id(), a, 0, ORE, n -> 0, online));
        assertEquals(0, siege.withdraw(first.id(), a, 0, ORE, n -> fail(), online));
        checkStock(ORE, 77);
        assertEquals(13, siege.withdraw(first.id(), a, 1, ORE, n -> Math.min(n, 13), online));
        checkStock(ORE, 64);
        siege.openStorage(first, core, b);
        assertEquals(0, siege.withdraw(first.id(), a, 2, ORE, n -> fail(), online));
        assertEquals(0, siege.withdraw(second.id(), b, 0, ORE, n -> fail(), online));
        siege.closeStorage(first.id());
        assertEquals(0, siege.withdraw(first.id(), b, 0, ORE, n -> fail(), online));
        checkStock(ORE, 64);
    }

    @Test
    void onlyDefeatEmptiesTheCore() {
        siege.deliver(ORE, 12, online);
        siege.offerRepair(first, core, a, false);
        siege.repair(first.id(), a, CoreRepair.Payment.COINS, p -> fail(), online);
        siege.advance(60, online);
        var enemies = new ArrayList<UUID>();
        siege.deploy(group -> {
            var id = new UUID(4, enemies.size());
            enemies.add(id);
            return id;
        });
        enemies.forEach(enemy -> siege.enemyDied(enemy, online));
        assertTrue(siege.openStorage(first, core, a));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
        assertTrue(siege.storageAccess(first.id()).isEmpty());
        assertEquals(0, siege.withdraw(first.id(), a, 0, ORE, n -> fail(), online));
        assertTrue(siege.openStorage(first, core, b));
        assertEquals(BigInteger.valueOf(12), left.getLast().view().assets().stock().get(ORE));
        assertEquals(left.getLast(), right.getLast());
        siege.advanceVote(1200, online, n -> 0);
        var next = siege.view().orElseThrow();
        assertEquals(BigInteger.valueOf(12), next.assets().stock().get(ORE));
        var resumed = new Siege(ZOMBIES, next);
        resumed.advance(next.ticksLeft(), online);
        assertTrue(resumed.openStorage(first, core, b));
        resumed.defenderDied(first.id());
        assertEquals(0, resumed.withdraw(first.id(), b, 0, ORE, n -> fail(), online));
        resumed.defenderDied(second.id());
        assertEquals(Siege.Outcome.DEFEAT, resumed.finishBattle(online));
        assertTrue(resumed.storageAccess(first.id()).isEmpty());
        assertTrue(left.getLast().view().assets().stock().isEmpty());
        assertEquals(left.getLast(), right.getLast());
        assertFalse(resumed.deliver(ORE, 7, online));
        var place = new Siege.Target(core, new Cell(3, 63, -12));
        TestWaves.finishRewards(resumed, online);
        assertEquals(Siege.Placement.PLACED, resumed.placeCore(place, Siege.Dimension.OVERWORLD, true, place,
                new Siege.Site() {
                    public boolean freeAndSupported(Cell pos) { return true; }
                    public boolean install(List<Cell> parts) { return true; }
                }, online));
        assertTrue(resumed.view().orElseThrow().assets().stock().isEmpty());
    }
}
