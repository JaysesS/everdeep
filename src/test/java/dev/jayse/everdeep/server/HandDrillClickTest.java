package dev.jayse.everdeep.server;

import dev.jayse.everdeep.client.HandDrillOverlay;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.HandDrill;
import dev.jayse.everdeep.siege.MiningRings;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class HandDrillClickTest {
    private final BlockPos center = new BlockPos(-8, 41, 12);
    private final HandDrill drill = new HandDrill(GearRarity.COMMON, 0);

    @Test
    void theSameTickCountdownUpdateLeavesTheDrillersPersonalResultVisible() {
        var core = new Cell(1, 64, 3);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var notices = new ArrayList<Participant.Notice>();
        var player = new Participant(new UUID(29, 1), Siege.Dimension.MINING, true, false, notices::add);
        var team = List.of(player);
        siege.advance(wave.preparationTicks() - 1001, team);
        notices.clear();
        var client = BusBuilder.builder().build();
        client.addListener(HandDrillOverlay::receive);
        var actionBar = new ArrayList<Component>();
        var display = new SiegeDisplay(message -> {
            var event = new ClientChatReceivedEvent.System(message, true);
            if (!client.post(event).isCanceled()) actionBar.add(event.getMessage());
        }, message -> {}, reward -> {}, alert -> {});
        var result = Component.translatable("everdeep.hand_drill.result", 9, 591);
        display.actionBar().accept(result);
        siege.advance(1, team);
        var update = notices.getFirst();
        assertEquals(1000, update.view().ticksLeft());
        display.send(siege, player, update);
        HandDrillOverlay.disconnect(new ClientPlayerNetworkEvent.LoggingOut(null, null, null));
        assertEquals(1, actionBar.size(), "Only the timer should occupy the shared action bar");
        assertEquals(SiegeMessages.banner(update.view(), SiegeMessages.phase(siege, update.view(), player), false),
                actionBar.getFirst());
    }

    private UseOnContext click(Direction face, boolean sneaking) {
        var hit = new BlockHitResult(Vec3.atCenterOf(center), face, center, false);
        return new UseOnContext(null, null, InteractionHand.MAIN_HAND, null, hit) {
            @Override public boolean isSecondaryUseActive() { return sneaking; }
        };
    }

    @ParameterizedTest
    @EnumSource(Direction.class)
    void scenario29SameNineBlocksWhenCrouchedOrStanding(Direction face) {
        var siege = new Siege(ZOMBIES);
        var player = new Participant(new UUID(29, 1), Siege.Dimension.MINING, true, false, notice -> {});
        for (boolean sneaking : List.of(false, true)) {
            var broken = new ArrayList<BlockPos>();
            var drops = new ArrayList<String>();
            var ore = center.relative(face.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST);
            var world = new HandDrill.World() {
                int wear;
                public HandDrill.Rock rock(Cell cell) {
                    var iron = SiegeData.pos(cell).equals(ore);
                    return new HandDrill.Rock(iron ? "iron_ore" : "stone", HandDrill.Level.IRON,
                            iron ? 3f : 1.5f, false, false, false);
                }
                public float speed(Cell cell) { return 6; }
                public boolean mine(Cell cell) {
                    broken.add(SiegeData.pos(cell));
                    drops.add(SiegeData.pos(cell).equals(ore) ? "raw_iron" : "cobblestone");
                    return true;
                }
                public int applyWear() { wear++; return 1; }
            };
            var pass = HandDrilling.plan(siege, player, drill, click(face, sneaking), world, () -> {}).orElseThrow();
            assertTrue(pass.ticks() > 1);
            assertFalse(pass.advance(pass.ticks() - 1, world));
            assertTrue(pass.advance(1, world));
            assertEquals(9, pass.mined());
            assertEquals(9, world.wear);
            assertEquals(9, broken.stream().distinct().count());
            assertEquals(1, drops.stream().filter("raw_iron"::equals).count());
            assertEquals(8, drops.stream().filter("cobblestone"::equals).count());
            for (var pos : broken) {
                var delta = pos.subtract(center);
                assertEquals(0, face.getAxis().choose(delta.getX(), delta.getY(), delta.getZ()));
                assertTrue(pos.distSqr(center) <= 2);
            }
        }
    }

    @Test
    void selectingTheDrillAndClickingInOneTickUsesTheNewToolsEfficiencyInBothDirections() {
        var siege = new Siege(ZOMBIES);
        var player = new Participant(new UUID(35, 1), Siege.Dimension.MINING, true, false, notice -> {});
        var tool = new HandDrill(GearRarity.RARE, 0);
        var world = new HandDrill.World() {
            int efficiency;

            public HandDrill.Rock rock(Cell cell) {
                return new HandDrill.Rock("stone", HandDrill.Level.IRON, 1.5f, false, false, false);
            }
            public float speed(Cell cell) {
                return new MiningRings.Bonus(30).speed(6 * tool.speedMultiplier() + efficiency);
            }
            public boolean mine(Cell cell) { return fail(); }
            public int applyWear() { return fail(); }
        };
        var click = click(Direction.UP, false);
        var enchanted = HandDrilling.plan(siege, player, tool, click, world, () -> world.efficiency = 5);
        assertEquals(3, enchanted.orElseThrow().ticks());
        var plain = HandDrilling.plan(siege, player, tool, click, world, () -> world.efficiency = 0);
        assertEquals(4, plain.orElseThrow().ticks());
    }
}
