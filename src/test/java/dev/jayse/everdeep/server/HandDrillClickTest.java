package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.HandDrill;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class HandDrillClickTest {
    private final BlockPos center = new BlockPos(-8, 41, 12);
    private final HandDrill drill = new HandDrill(GearRarity.COMMON, 0);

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
                public void damage() { wear++; }
            };
            var pass = HandDrilling.plan(siege, player, drill, click(face, sneaking), world).orElseThrow();
            assertFalse(pass.advance(14, world));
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
}
