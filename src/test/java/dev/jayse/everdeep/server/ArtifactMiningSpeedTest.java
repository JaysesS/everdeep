package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.MiningSignal;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.MiningRings;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtifactMiningSpeedTest {
    private final Siege siege = new Siege(ZOMBIES);
    private final MiningSpeed speed = new MiningSpeed();
    private final UUID first = new UUID(35, 1);
    private final UUID second = new UUID(35, 2);

    @SuppressWarnings("unchecked")
    private Artifacts rings() {
        Artifacts.Inventory<Artifacts.Kind> items = mock(Artifacts.Inventory.class);
        when(items.slots()).thenReturn(2);
        when(items.item(0)).thenReturn(Artifacts.Kind.MINER_RING);
        when(items.item(1)).thenReturn(Artifacts.Kind.PROSPECTOR_RING);
        when(items.artifact(any())).thenAnswer(call -> call.getArgument(0));
        when(items.rarity(any())).thenReturn(GearRarity.RARE);
        when(items.count(any())).thenReturn(1);
        return Siege.artifacts(items);
    }

    @Test
    void picksAndWholePassesAdvanceOnlyTheOwnersDisplayAndRemovalClearsItImmediately() {
        var worn = rings();
        var owner = new ArrayList<MiningSignal>();
        var ally = new ArrayList<MiningSignal>();
        speed.update(siege, first, worn, 0, owner::add);
        speed.update(siege, second, worn, 0, ally::add);
        int fixed = siege.mining(first, worn).percent();
        assertTrue(fixed > 0);
        speed.update(siege, first, worn, 1, owner::add);
        int step = siege.mining(first, worn).percent() - fixed;
        assertTrue(step > 0);
        speed.update(siege, first, worn, 0, owner::add);
        speed.update(siege, first, worn, 9, owner::add);
        speed.update(siege, second, worn, 0, ally::add);
        assertEquals(List.of(fixed, fixed + step, fixed + 2 * step),
                owner.stream().map(MiningSignal::percent).toList());
        assertEquals(List.of(new MiningSignal(fixed)), ally);
        siege.advanceMining(100);
        speed.update(siege, first, worn, 0, owner::add);
        assertEquals(new MiningSignal(fixed), owner.getLast());
        speed.update(siege, first, worn, 1, owner::add);
        speed.update(siege, first, new Artifacts(), 0, owner::add);
        assertEquals(new MiningSignal(0), owner.getLast());
        speed.update(siege, first, worn, 0, owner::add);
        assertEquals(new MiningSignal(fixed), owner.getLast());
        speed.logout(second);
        speed.update(siege, second, worn, 0, ally::add);
        assertEquals(List.of(new MiningSignal(fixed), new MiningSignal(fixed)), ally);
    }

    @Test
    void firstHitUsesTheNewPickaxesEfficiencyEvenBeforeTheNextPlayerTick() {
        var bonus = new MiningRings.Bonus(50);
        int[] efficiency = {26};
        Supplier<Float> stone = () -> bonus.speed(8 + efficiency[0]) / 1.5f / 30;
        float ordinary = MiningSpeed.measurePickaxe(rings(), () -> efficiency[0] = 0, stone);
        assertEquals(12f / 45, ordinary);
        assertTrue(ordinary < 1);
        float enchanted = MiningSpeed.measurePickaxe(rings(), () -> efficiency[0] = 26, stone);
        assertEquals(51f / 45, enchanted);
        assertTrue(enchanted >= 1);
        assertEquals(enchanted, MiningSpeed.measurePickaxe(new Artifacts(), () -> fail("no rings"), stone));
    }
}
