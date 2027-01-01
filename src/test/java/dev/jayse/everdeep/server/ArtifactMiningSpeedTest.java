package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.MiningSignal;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtifactMiningSpeedTest {
    private final Siege siege = new Siege(ZOMBIES);
    private final MiningSpeed speed = new MiningSpeed();
    private final UUID first = new UUID(35, 1);
    private final UUID second = new UUID(35, 2);

    @SuppressWarnings("unchecked")
    private Artifacts rings(GearRarity rarity) {
        Artifacts.Inventory<Artifacts.Kind> items = mock(Artifacts.Inventory.class);
        when(items.slots()).thenReturn(2);
        when(items.item(0)).thenReturn(Artifacts.Kind.MINER_RING);
        when(items.item(1)).thenReturn(Artifacts.Kind.PROSPECTOR_RING);
        when(items.artifact(any())).thenAnswer(call -> call.getArgument(0));
        when(items.rarity(any())).thenReturn(rarity);
        when(items.count(any())).thenReturn(1);
        return Siege.artifacts(items);
    }

    @Test
    void picksAndWholePassesAdvanceOnlyTheOwnersDisplayAndRemovalClearsItImmediately() {
        var worn = rings(GearRarity.RARE);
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
    void firstModelFirstHitUsesTheNewPickaxesEfficiencyEvenBeforeTheNextPlayerTick() {
        var worn = rings(GearRarity.LEGENDARY);
        int[] efficiency = {26};
        Supplier<Float> stone = () -> siege.mining(first, worn).speed(8 + efficiency[0]) / 1.5f / 30;
        MiningSpeed.refreshPickaxe(worn, () -> efficiency[0] = 0);
        float ordinary = stone.get();
        assertEquals(12f / 45, ordinary);
        assertTrue(ordinary < 1);
        MiningSpeed.refreshPickaxe(worn, () -> efficiency[0] = 26);
        float enchanted = stone.get();
        assertEquals(51f / 45, enchanted);
        assertTrue(enchanted >= 1);
        var empty = new Artifacts();
        MiningSpeed.refreshPickaxe(empty, () -> fail("no rings"));
        float noRings = siege.mining(first, empty).speed(8 + efficiency[0]) / 1.5f / 30;
        assertEquals(34f / 45, noRings, 1e-6f);
    }

    @ParameterizedTest
    @CsvSource({"0, 1, 0.26666667", "5, 8, 0.24"})
    void firstModelAnUnenchantedPickaxeCannotFinishAnEarlierDelayedHit(int stop, int change, float expected) {
        var worn = rings(GearRarity.LEGENDARY);
        int[] efficiency = {26};
        var bonus = siege.mining(first, worn);
        float initial = bonus.speed(8 + efficiency[0]) / 3 / 30;
        var swing = new PickaxeProgress(initial, bonus.percent(), () -> efficiency[0] != 26);
        for (int tick = 0; tick <= change; tick++) {
            int selected = tick < change ? 26 : 0;
            PickaxeProgress.beforeTick(tick <= stop, tick > stop,
                    () -> MiningSpeed.refreshPickaxe(worn, () -> efficiency[0] = selected),
                    () -> fail("only one target"));
            float speed = (8f + efficiency[0]) / (tick >= 2 ? 5 : 1);
            float rate = bonus.speed(speed) / 3 / 30;
            float progress = swing.rate(tick, rate, bonus.percent()) * (tick + 1);
            if (tick == stop) assertTrue(progress < .7f);
            if (tick >= stop) assertTrue(progress < 1f, "premature break at " + progress);
            if (tick == change) assertEquals(expected, progress, 1e-6);
        }
    }
}
