package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Turret;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TurretFireTest {
    private final Cell gun = new Cell(-2, 70, 0);
    private final Turret.Target target = new Turret.Target(new UUID(2, 1), 3.5, 70.5, .5);

    @Test
    void theBarrelItselfDoesNotBlockTheShotButTheNextWallDoes() {
        var origin = SiegeData.pos(gun);
        var wall = new BlockPos(-1, 70, 0);
        assertTrue(TurretFire.visible(pos -> origin.equals(pos) ? Shapes.block() : Shapes.empty(), gun, target));
        assertFalse(TurretFire.visible(pos -> wall.equals(pos) ? Shapes.block() : Shapes.empty(), gun, target));
        var slab = Shapes.box(0, 0, 0, 1, .4, 1);
        assertTrue(TurretFire.visible(pos -> wall.equals(pos) ? slab : Shapes.empty(), gun, target));
    }

    @Test
    void theReportUsesActualRemainingHealthAndAmmoAfterImpact() {
        var shot = new Turret.Shot(gun, target, 6, 0, 12);
        var name = Component.literal("A");
        assertEquals(Component.translatable("everdeep.turret.shot", name, 14.125f,
                        Component.translatable("everdeep.turret.ammo", 0, 64), 12),
                TurretFire.report(shot, name, 14.125f));
    }
}
