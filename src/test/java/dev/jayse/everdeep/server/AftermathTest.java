package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AftermathTest {
    private final Cell core = new Cell(0, 70, 0);
    private final Cell chest = new Cell(1, 70, 6);
    private final Level level = mock(Level.class);
    private final WallBlocks blocks = mock(WallBlocks.class);

    @Test
    void victoryHealsOnlySurvivorsAndLeavesTheRemainingChestItemsInTheGap() {
        var left = new ArrayList<Participant.Notice>();
        var right = new ArrayList<Participant.Notice>();
        var team = List.of(new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add),
                new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add));
        var wave = Wave.announce(1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        assertTrue(siege.deliver("minecraft:raw_iron", 7, team));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var enemies = new ArrayList<UUID>();
        assertTrue(siege.deploy(group -> {
            var id = new UUID(2, enemies.size() + 1);
            enemies.add(id);
            return id;
        }));
        var wall = new Cell(-2, 70, 6);
        var boards = new Cell(-1, 70, 6);
        var ore = new Cell(0, 70, 6);
        var stone = Breach.Block.of("minecraft:stone", 1.5F);
        var coreBlock = new Breach.Block("everdeep:base_core", 5);
        var terrain = new HashMap<>(Map.of(core, coreBlock, wall, stone, boards, Breach.Block.of("minecraft:oak_planks", 2),
                ore, Breach.Block.of("minecraft:iron_ore", 3), chest, Breach.Block.of("minecraft:chest", 2.5F)));
        when(blocks.material(any())).thenAnswer(call -> terrain.get(SiegeData.cell(call.getArgument(0))));
        var slots = mock(BaseContainerBlockEntity.class);
        when(level.getBlockEntity(SiegeData.pos(chest))).thenReturn(slots);
        var ground = new ArrayList<String>();
        when(level.destroyBlock(any(), anyBoolean())).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            var old = terrain.remove(SiegeData.cell(pos));
            if (old == null) return false;
            if ((boolean) call.getArgument(1)) ground.add(old.id());
            // ChestBlock.onRemove spills these slots independently of the block loot table.
            if (level.getBlockEntity(pos) == slots) ground.addAll(List.of("bread", "apple"));
            return true;
        });
        var leftStages = new ArrayList<Integer>();
        var rightStages = new ArrayList<Integer>();
        var data = new SiegeData(siege);
        var walls = data.walls(() -> new SiegeWalls(level, blocks,
                () -> List.of(viewer(wall, leftStages), viewer(wall, rightStages))));
        long battle = siege.battleId();
        int original = siege.remaining(wall, stone);
        int limit = terrain.values().stream().mapToInt(Breach.Block::strength).max().orElseThrow();
        var hits = List.of(new Breach.Blow(enemies.get(0), wall), new Breach.Blow(enemies.get(1), boards),
                new Breach.Blow(enemies.get(2), ore), new Breach.Blow(enemies.get(3), chest),
                new Breach.Blow(enemies.get(4), chest), new Breach.Blow(enemies.get(5), core));
        long tick = CoreAttack.INTERVAL;
        assertTrue(siege.breach(tick, hits, walls));
        int damaged = siege.remaining(wall, stone);
        assertTrue(damaged > 0 && damaged < original);
        for (int i = 1; i < limit && terrain.size() > 2; i++) {
            tick += CoreAttack.INTERVAL;
            assertTrue(siege.breach(tick, hits.subList(1, hits.size()), walls));
        }
        assertEquals(Map.of(wall, stone, core, coreBlock), terrain);
        assertEquals(List.of("bread", "apple"), ground);
        assertEquals("bread", pickUp(siege, team.getFirst(), ground));
        assertEquals(Siege.Outcome.UNDECIDED, data.finishBattle(battle, team, part -> fail(), (center, assets) -> fail()));
        assertEquals(damaged, siege.remaining(wall, stone));
        assertEquals(1, leftStages.size());
        assertTrue(leftStages.getFirst() >= 0);
        assertEquals(leftStages, rightStages);
        for (var enemy : enemies) assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, data.finishBattle(battle, team, part -> fail(), (center, assets) -> fail()));
        assertEquals(Siege.Outcome.UNDECIDED, data.finishBattle(battle, team, part -> fail(), (center, assets) -> fail()));
        assertFalse(siege.breach(tick + CoreAttack.INTERVAL, hits, walls));
        assertEquals(2, leftStages.size());
        assertEquals(-1, leftStages.getLast());
        assertEquals(leftStages, rightStages);
        assertEquals(left, right);
        assertEquals(Siege.Stage.REWARD, left.getLast().view().stage());
        assertEquals(original, siege.remaining(wall, stone));
        assertEquals(Map.of(wall, stone, core, coreBlock), terrain);
        assertEquals(List.of("apple"), ground);
        verify(level).destroyBlock(SiegeData.pos(chest), false);
        verify(level, never()).destroyBlock(SiegeData.pos(core), false);
        verifyNoInteractions(slots);
        var saved = data.save(new CompoundTag(), null);
        var loaded = SiegeData.load(saved, ZOMBIES).siege();
        assertTrue(loaded.breaches().isEmpty());
        assertEquals(Map.of("minecraft:raw_iron", BigInteger.valueOf(7)), loaded.view().orElseThrow().assets().stock());
        assertEquals(Siege.Outcome.UNDECIDED, loaded.finishBattle(team));
        assertEquals("apple", pickUp(loaded, team.getLast(), ground));
        assertTrue(ground.isEmpty());
    }

    private String pickUp(Siege siege, Participant player, List<String> ground) {
        var pickup = new ItemEntityPickupEvent.Pre(null, null);
        SiegePlayers.checkPickup(pickup, siege, player.id());
        assertEquals(TriState.DEFAULT, pickup.canPickup());
        return ground.removeFirst();
    }

    private SiegeWalls.Viewer viewer(Cell wall, List<Integer> stages) {
        return new SiegeWalls.Viewer(new Vec3(0, 70, 1), packet -> {
            if (packet.getPos().equals(SiegeData.pos(wall))) stages.add(packet.getProgress());
        });
    }

    @Test
    void losingTheCoreDiscardsTheStockWithoutUsingTheBreachDropPath() {
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        var team = List.of(player);
        assertTrue(siege.deliver("minecraft:raw_iron", 7, team));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.defenderDied(player));
        var removed = new ArrayList<Cell>();
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team, removed::add, center -> assertEquals(core, center)));
        assertEquals(9, removed.size());
        assertTrue(removed.contains(core));
        assertTrue(siege.lastDefeat().orElseThrow().assets().stock().isEmpty());
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team, part -> fail(), center -> fail()));
    }

    @Test
    void aShulkerBoxCannotCarryItsContentsAwayAsBlockLoot() {
        var pos = SiegeData.pos(chest);
        var box = mock(ShulkerBoxBlockEntity.class);
        when(level.getBlockEntity(pos)).thenReturn(box);
        when(level.destroyBlock(pos, false)).thenReturn(false, true, false);
        var contents = new ArrayList<>(List.of("bread", "apple", "bread"));
        var drops = new HashMap<BlockPos, List<String>>();
        doAnswer(call -> {
            BlockPos at = call.getArgument(0);
            assertSame(box, call.getArgument(1));
            assertFalse(contents.isEmpty());
            drops.put(at, List.copyOf(contents));
            contents.clear();
            return null;
        }).when(blocks).spill(any(), any());
        var walls = new SiegeWalls(level, blocks, List::of);
        assertFalse(walls.removeWithoutDrops(chest));
        assertTrue(drops.isEmpty());
        assertEquals(List.of("bread", "apple", "bread"), contents);
        assertTrue(walls.removeWithoutDrops(chest));
        assertTrue(contents.isEmpty());
        assertFalse(walls.removeWithoutDrops(chest));
        assertEquals(Map.of(pos, List.of("bread", "apple", "bread")), drops);
        verify(level, never()).destroyBlock(pos, true);
    }
}
