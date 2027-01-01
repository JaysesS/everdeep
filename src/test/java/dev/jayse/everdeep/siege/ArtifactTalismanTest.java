package dev.jayse.everdeep.siege;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestBags.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactTalismanTest {
    private final Siege siege = new Siege(ZOMBIES);
    private final Player player = new Player();
    private final Participant miner = new Participant(new UUID(41, 1), Siege.Dimension.MINING, true, false, notice -> {});
    private final Stack talisman = new Stack("master_talisman");

    @ParameterizedTest
    @CsvSource({"COMMON,10", "UNCOMMON,20", "RARE,30", "EPIC,45", "LEGENDARY,60"})
    void firstModelChecksTheEntireRangeOnceForEachRarity(GearRarity rarity, int chance) {
        talisman.rarity = rarity;
        player.inventory.put(40, talisman);
        var worn = Siege.artifacts(player);
        for (int roll = 0; roll < 100; roll++) {
            int value = roll;
            assertEquals(roll < chance ? 0 : 1, worn.toolWear(1, bound -> {
                assertEquals(100, bound);
                return value;
            }));
        }
    }

    @ParameterizedTest
    @EnumSource(GearRarity.class)
    void oneUnitIsSavedOrSpentOnlyByTheWearerAndOnlyOnce(GearRarity rarity) {
        talisman.rarity = rarity;
        player.inventory.put(40, talisman);
        var worn = Siege.artifacts(player);
        assertTrue(worn.protectsTools());
        assertEquals(0, worn.toolWear(1, bound -> 0));
        assertEquals(1, worn.toolWear(1, bound -> bound - 1));
        assertEquals(0, worn.toolWear(0, bound -> fail("no cost after enchantments")));
        assertEquals(-1, worn.toolWear(-1, bound -> fail("repair")));
        assertEquals(1, Siege.artifacts(new Player()).toolWear(1, bound -> fail("ally")));
        player.inventory.put(41, talisman);
        var rolls = new ArrayDeque<>(List.of(0, 99, 99));
        assertEquals(2, Siege.artifacts(player).toolWear(3, bound -> rolls.remove()));
        assertTrue(rolls.isEmpty());
        player.inventory.clear();
        assertFalse(Siege.artifacts(player).protectsTools());
        assertEquals(1, Siege.artifacts(player).toolWear(1, bound -> fail("removed")));
    }

    @ParameterizedTest
    @EnumSource(Bag.Kind.class)
    void threeSavedUnitsLeaveTheSameNineBlocksAndSixWear(Bag.Kind kind) {
        player.inventory.put(1, new Stack(kind.path()));
        player.open(1);
        player.put(8, talisman, Bag.Cargo.ARTIFACT);
        var protectedPass = drill(0, List.of(0, 99, 99, 0, 99, 99, 99, 99, 0));
        player.put(8, EMPTY);
        var ordinary = drill(0, List.of());
        assertEquals(9, ordinary.mined());
        assertEquals(ordinary.mined(), protectedPass.mined());
        assertEquals(ordinary.remaining() + 3, protectedPass.remaining());
        assertEquals(6, protectedPass.wear());
        assertEquals(9, ordinary.wear());
    }

    @Test
    void rejectedBlocksCostNothingAndSavingsDoNotChangeTheMiningBonus() {
        player.inventory.put(1, new Stack("miner_ring"));
        int bonus = siege.mining(miner.id(), Siege.artifacts(player)).percent();
        assertTrue(bonus > 0);
        player.inventory.put(2, talisman);
        assertEquals(new Result(0, 0, new HandDrill(GearRarity.COMMON, 0).remaining()),
                drill(0, List.of(), false));
        assertEquals(6, drill(0, List.of(0, 99, 99, 0, 99, 99, 99, 99, 0)).wear());
        assertEquals(bonus, siege.mining(miner.id(), Siege.artifacts(player)).percent());
    }

    @Test
    void theLastUseCanSurviveUntilTheFirstRealExpense() {
        var tool = new HandDrill(GearRarity.COMMON, 0);
        player.inventory.put(40, talisman);
        assertEquals(new Result(3, 1, 0), drill(tool.durability() - 1, List.of(0, 0, 99)));
        assertEquals(new Result(9, 0, 1), drill(tool.durability() - 1, Collections.nCopies(9, 0)));
    }

    private record Result(int mined, int wear, int remaining) {}

    private Result drill(int damage, List<Integer> values) {
        return drill(damage, values, true);
    }

    private Result drill(int damage, List<Integer> values, boolean allowed) {
        var tool = new HandDrill(GearRarity.COMMON, damage);
        var rolls = new ArrayDeque<>(values);
        var world = new HandDrill.World() {
            int drops;
            int wear;

            @Override public HandDrill.Rock rock(Cell cell) {
                return new HandDrill.Rock("stone", HandDrill.Level.IRON, 1.5f, false, false, false);
            }
            @Override public float speed(Cell cell) { return 6; }
            @Override public boolean mine(Cell cell) {
                if (!allowed) return false;
                drops++;
                return true;
            }
            @Override public int applyWear() {
                int spent = Siege.artifacts(player).toolWear(1, bound -> rolls.remove());
                wear += spent;
                return spent;
            }
        };
        var pass = siege.drill(miner, tool, new Cell(8, 24, 8), HandDrill.Axis.Y, world).orElseThrow();
        assertFalse(pass.advance(pass.ticks() - 1, world));
        assertEquals(values.size(), rolls.size());
        assertTrue(pass.advance(1, world));
        assertTrue(rolls.isEmpty());
        assertTrue(pass.advance(1, world));
        assertEquals(pass.mined(), world.drops);
        return new Result(world.drops, world.wear, tool.remaining() - world.wear);
    }
}
