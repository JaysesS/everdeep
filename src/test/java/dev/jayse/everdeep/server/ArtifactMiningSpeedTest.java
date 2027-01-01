package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.MiningSignal;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtifactMiningSpeedTest {
    private final Siege siege = new Siege(ZOMBIES);
    private final MiningSpeed speed = new MiningSpeed();
    private final UUID first = new UUID(35, 1);
    private final UUID second = new UUID(35, 2);

    @SuppressWarnings("unchecked")
    private Artifacts rings(GearRarity rarity, Artifacts.Kind... kinds) {
        Artifacts.Inventory<Artifacts.Kind> items = mock(Artifacts.Inventory.class);
        when(items.slots()).thenReturn(kinds.length);
        for (int i = 0; i < kinds.length; i++) when(items.item(i)).thenReturn(kinds[i]);
        when(items.artifact(any())).thenAnswer(call -> call.getArgument(0));
        when(items.rarity(any())).thenReturn(rarity);
        when(items.count(any())).thenReturn(1);
        return Siege.artifacts(items);
    }

    private Artifacts rings(GearRarity rarity) {
        return rings(rarity, Artifacts.Kind.MINER_RING, Artifacts.Kind.PROSPECTOR_RING);
    }

    @Test
    void anUnsupportedWorldNeverStartsAnEverdeepHit() {
        var saved = new CompoundTag();
        saved.putInt("format", Integer.MAX_VALUE);
        var data = SiegeData.load(saved, ZOMBIES);
        assertFalse(data.readable());
        assertNull(PickaxeProgress.start(data, first, .1f, () -> false));
        assertEquals(saved, data.save(new CompoundTag(), null));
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
        MiningSpeed.refreshTool(worn, true, null, null, () -> efficiency[0] = 0);
        float ordinary = stone.get();
        assertEquals(12f / 45, ordinary);
        assertTrue(ordinary < 1);
        MiningSpeed.refreshTool(worn, true, null, null, () -> efficiency[0] = 26);
        float enchanted = stone.get();
        assertEquals(51f / 45, enchanted);
        assertTrue(enchanted >= 1);
        var empty = new Artifacts();
        MiningSpeed.refreshTool(empty, true, null, null, () -> fail("no rings"));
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
            boolean delayed = tick > stop;
            PickaxeProgress.beforeTick(!delayed, delayed,
                    () -> MiningSpeed.refreshTool(worn, true, delayed ? null : swing, delayed ? swing : null,
                            () -> efficiency[0] = selected),
                    () -> fail("only one target"));
            float speed = (8f + efficiency[0]) / (tick >= 2 ? 5 : 1);
            float rate = bonus.speed(speed) / 3 / 30;
            float progress = swing.rate(tick, rate, bonus.percent()) * (tick + 1);
            if (tick == stop) assertTrue(progress < .7f);
            if (tick >= stop) assertTrue(progress < 1f, "premature break at " + progress);
            if (tick == change) assertEquals(expected, progress, 1e-6);
        }
    }

    @Test
    void aRingEquippedMidHitOnlyKeepsItsOwnHitsEquipmentCurrent() {
        var empty = new Artifacts();
        var before = new PickaxeProgress(.1f, 0);
        var during = new PickaxeProgress(.1f, 0);
        var after = new PickaxeProgress(.1f, 0);
        int[] efficiency = {26};
        MiningSpeed.refreshTool(empty, true, before, null, () -> fail("no rings yet"));
        MiningSpeed.refreshTool(rings(GearRarity.RARE), true, during, before, () -> efficiency[0] = 5);
        assertEquals(5, efficiency[0]);
        MiningSpeed.refreshTool(empty, false, null, before, () -> efficiency[0] = 0);
        assertEquals(0, efficiency[0]);
        MiningSpeed.refreshTool(empty, true, during, null, () -> efficiency[0] = 10);
        assertEquals(10, efficiency[0]);
        MiningSpeed.refreshTool(empty, true, after, null, () -> fail("unrelated swing"));
        MiningSpeed.refreshTool(rings(GearRarity.RARE), false, null, null, () -> fail("ordinary shovel use"));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 8})
    void equippingAndRemovingARingBetweenSamplesUpdatesOnlyExistingHitsOfThatPlayer(int tick) {
        var empty = new Artifacts();
        var owner = new ArrayList<MiningSignal>();
        var delayed = speed.start(first, 34f / 90, () -> true);
        var current = speed.start(first, 34f / 90, () -> true);
        var ally = speed.start(second, 34f / 90, () -> true);
        speed.update(siege, first, rings(GearRarity.LEGENDARY), 0, owner::add);
        speed.update(siege, first, empty, 0, owner::add);
        assertTrue(owner.getFirst().percent() > 0);
        assertEquals(0, owner.getLast().percent());
        var next = speed.start(first, 34f / 90, () -> true);
        int[] efficiency = {26};
        PickaxeProgress.beforeTick(false, true,
                () -> MiningSpeed.refreshTool(empty, true, null, delayed, () -> efficiency[0] = 0),
                () -> fail("only one target"));
        float rate = (8f + efficiency[0]) / 3 / 30;
        assertEquals(8f / 90 * (tick + 1), delayed.rate(tick, rate, 0) * (tick + 1), 1e-6);
        MiningSpeed.refreshTool(empty, false, current, null, () -> efficiency[0] = 5);
        assertEquals(5, efficiency[0]);
        MiningSpeed.refreshTool(empty, true, ally, null, () -> fail("other player"));
        MiningSpeed.refreshTool(empty, true, next, null, () -> fail("later hit"));
    }

    @Test
    void aDeferredObserverReturnCountsBeforeTheNextDropOnlyAfterTheRingFits() {
        var saved = new CompoundTag();
        var ring = new CompoundTag();
        ring.putString("id", "everdeep:miner_ring");
        ring.putInt("count", 1);
        ObserverItems.hold(saved, ring);
        var owner = new ArrayList<MiningSignal>();
        var empty = new Artifacts();
        var before = speed.start(first, 34f / 90, () -> true);
        ObserverItems.deliver(saved, item -> ObserverItems.insert(() -> item, () -> fail("full inventory")));
        MiningSpeed.refreshTool(empty, true, null, before, () -> fail("not returned yet"));

        var delayed = speed.start(first, 34f / 90, () -> true);
        var inventory = new ArrayList<CompoundTag>();
        ObserverItems.deliver(saved, item -> ObserverItems.insert(() -> {
            inventory.add(item);
            return null;
        }, () -> {
            assertEquals(List.of(ring), inventory);
            speed.update(siege, first, rings(GearRarity.RARE, Artifacts.Kind.MINER_RING), 0, owner::add);
        }));
        ObserverItems.deliver(saved.copy(), item -> fail("already returned"));
        assertEquals(ring, inventory.removeFirst());
        speed.update(siege, first, empty, 0, owner::add);
        assertEquals(2, owner.size());
        assertTrue(owner.getFirst().percent() > 0);
        assertEquals(0, owner.getLast().percent());
        int[] efficiency = {26};
        MiningSpeed.refreshTool(empty, true, null, delayed, () -> efficiency[0] = 0);
        float progress = delayed.rate(8, (8f + efficiency[0]) / 90, 0) * 9;
        assertEquals(.8f, progress, 1e-6);
    }

    @Test
    void carryingOnlyTheProspectorBetweenSamplesCountsEvenWithoutALabelChange() {
        var empty = new Artifacts();
        var owner = new ArrayList<MiningSignal>();
        var delayed = speed.start(first, 34f / 90, () -> true);
        speed.update(siege, first, rings(GearRarity.COMMON, Artifacts.Kind.PROSPECTOR_RING), 0, owner::add);
        speed.update(siege, first, empty, 0, owner::add);
        assertTrue(owner.isEmpty());
        int[] efficiency = {26};
        MiningSpeed.refreshTool(empty, true, null, delayed, () -> efficiency[0] = 0);
        assertEquals(0, efficiency[0]);
        speed.logout(first);
        var rejoined = speed.start(first, 34f / 90, () -> true);
        MiningSpeed.refreshTool(empty, true, null, rejoined, () -> fail("previous session"));
    }

    @ParameterizedTest
    @CsvSource({"true, false, 8, 0.8", "false, true, 15, 0.42666667", "false, false, 15, 0.42666667"})
    void firstModelAnOngoingRingHitUsesTheNewToolEvenAfterRemoval(
            boolean pickaxe, boolean keepRing, int elapsed, float expected) {
        var rings = rings(GearRarity.LEGENDARY);
        var worn = keepRing ? rings : new Artifacts();
        int[] efficiency = {26};
        var bonus = siege.mining(first, rings);
        float initial = bonus.speed(pickaxe ? 34 : 1) / (pickaxe ? 3f : .5f) / 30;
        var hit = new PickaxeProgress(initial, bonus.percent(), () -> true);
        PickaxeProgress.beforeTick(false, true,
                () -> MiningSpeed.refreshTool(worn, pickaxe, null, hit, () -> efficiency[0] = 0),
                () -> fail("only the delayed target remains"));
        float rate = pickaxe ? siege.mining(first, worn).speed(8 + efficiency[0]) / 3 / 30
                            : (2f + efficiency[0]) / 5 / .5f / 30;
        float result = hit.rate(elapsed, rate, siege.mining(first, worn).percent()) * (elapsed + 1);
        assertEquals(expected, result, 1e-6);
        assertTrue(result < 1);
    }
}
