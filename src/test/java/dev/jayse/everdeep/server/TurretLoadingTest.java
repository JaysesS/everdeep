package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.EnumMap;
import java.util.UUID;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static net.minecraft.world.InteractionHand.*;
import static org.junit.jupiter.api.Assertions.*;

class TurretLoadingTest {
    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void oneClickUsesOneHandAndTheSecondPlayerOnlyFillsTheRemainingSpace(Weapon.Kind kind) {
        var core = new Cell(20, 70, 0);
        var position = new Cell(24, 70, 0);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 2, core, ZOMBIES)));
        var one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, n -> {});
        assertTrue(siege.installWeapon(one, position, kind, GearRarity.RARE, 0, () -> true));
        var held = new EnumMap<InteractionHand, Integer>(InteractionHand.class);
        held.put(MAIN_HAND, 59);
        held.put(OFF_HAND, 20);
        assertTrue(WeaponBlock.load(siege, position, kind, one, MAIN_HAND, held::get, (hand, n) -> held.merge(hand, -n, Integer::sum)));
        assertEquals(0, held.get(MAIN_HAND));
        assertEquals(20, held.get(OFF_HAND));
        assertFalse(WeaponBlock.load(siege, position, kind, one, OFF_HAND, held::get, (hand, n) -> fail()));
        assertEquals(59, siege.weaponAt(position).orElseThrow().ammo());
        assertTrue(WeaponBlock.load(siege, position, kind, two, MAIN_HAND, held::get, (hand, n) -> held.merge(hand, -n, Integer::sum)));
        assertEquals(15, held.get(OFF_HAND));
        assertFalse(WeaponBlock.load(siege, position, kind, one, MAIN_HAND, held::get, (hand, n) -> fail()));
        assertEquals(64, siege.weaponAt(position).orElseThrow().ammo());
    }
}
