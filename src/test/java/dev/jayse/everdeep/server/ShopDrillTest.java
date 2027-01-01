package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.HandDrill;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Shop;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ShopDrillTest implements AutoDrill.Ground {
    private static final String DUST = "minecraft:redstone";
    private static final String RAW = "minecraft:raw_iron";
    private static final String INGOT = "minecraft:iron_ingot";
    private final Cell core = new Cell(-4, 70, 10);
    private final Cell machine = new Cell(15, 75, 43);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final List<Participant> team = List.of(one, two);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 2, core, ZOMBIES)));

    private boolean wire;

    @Override public AutoDrill.Target target(Cell cell) {
        if (cell.z() != machine.z() || cell.x() < machine.x()) return AutoDrill.Surface.AIR;
        if (wire && cell.x() == machine.x()) return new AutoDrill.Rock(0, HandDrill.Level.IRON, true);
        return new AutoDrill.Rock(3, HandDrill.Level.IRON);
    }

    @Override public Optional<Map<String, Integer>> mine(Cell part, HandDrill.Level tool) {
        if (wire) {
            if (part.x() == machine.x()) return Optional.of(Map.of(DUST, 1));
            if (part.y() < machine.y() - 1) return Optional.of(Map.of(DUST, 4));
        }
        return Optional.of(part.x() == machine.x() ? Map.of(DUST, 4) : Map.of(RAW, 1));
    }

    private void start() {
        assertTrue(siege.installDrill(Siege.Dimension.MINING, machine, GearRarity.COMMON, () -> true));
        assertEquals(1, siege.fuelDrill(machine, 1));
    }

    private void beforeDelivery(Siege active) {
        assertTrue(active.runDrill(machine, this, team));
        var state = active.drillAt(machine).orElseThrow();
        for (int tick = 1; tick < state.duration() - 1; tick++) assertTrue(active.runDrill(machine, this, team));
    }

    private Siege reload(Siege active) {
        var tag = new SiegeData(active).save(new CompoundTag(), null);
        return SiegeData.load(tag, ZOMBIES).siege();
    }

    @Test
    void reclaimedWireGoesIntoStorageButOnlyFreshOreInTheNextLayerUnlocksDust() {
        wire = true;
        start();
        beforeDelivery(siege);
        assertTrue(siege.runDrill(machine, this, team));
        var first = left.getLast().view().assets();
        assertEquals(BigInteger.ONE, first.stock().get(DUST));
        assertTrue(first.shop().isEmpty());
        beforeDelivery(siege);
        assertTrue(siege.runDrill(machine, this, team));
        var second = right.getLast().view().assets();
        assertEquals(BigInteger.valueOf(6), second.stock().get(DUST));
        assertEquals(Set.of(DUST), second.shop());
        assertEquals(left, right);
    }

    @Test
    void deliveryUnlocksDustInBothOpenMenusBeforeAnyoneWithdrawsIt() {
        start();
        var first = siege.offerRepair(one, core, one.id(), false).orElseThrow();
        var second = siege.offerRepair(two, core, two.id(), false).orElseThrow();
        beforeDelivery(siege);
        assertTrue(left.isEmpty());
        assertTrue(siege.runDrill(machine, this, team));
        var assets = siege.view().orElseThrow().assets();
        assertEquals(Map.of(DUST, BigInteger.valueOf(4), RAW, BigInteger.ONE), assets.stock());
        assertEquals(Set.of(DUST), assets.shop());
        assertEquals(left, right);
        for (var notice : left) {
            var delivered = notice.view().assets();
            assertEquals(delivered.stock().containsKey(DUST), delivered.shop().contains(DUST));
        }
        var goods = Menu.refresh(first, left.getLast().view()).terms().goods();
        assertEquals(goods, Menu.refresh(second, right.getLast().view()).terms().goods());
        assertEquals(1, goods.stream().filter(lot -> lot.item().equals(DUST)).count());
        assertFalse(goods.stream().anyMatch(lot -> lot.item().equals(INGOT)));
        assertEquals(assets, reload(siege).view().orElseThrow().assets());
        assertEquals(0, assets.coins());
        assertEquals(0, assets.earned());
    }

    @Test
    void withdrawalAndTheNextLayerDoNotReopenGoodsOrCreditCoins() {
        start();
        beforeDelivery(siege);
        assertTrue(siege.runDrill(machine, this, team));
        var goods = Shop.catalog(siege.view().orElseThrow());
        var access = new UUID(2, 1);
        assertTrue(siege.openStorage(one, core, access));
        assertEquals(4, siege.withdraw(one.id(), access, 0, DUST, n -> n, team));
        assertEquals(1, siege.withdraw(one.id(), access, 1, RAW, n -> n, team));
        assertTrue(siege.view().orElseThrow().assets().stock().isEmpty());
        assertEquals(goods, Shop.catalog(reload(siege).view().orElseThrow()));
        beforeDelivery(siege);
        assertTrue(siege.runDrill(machine, this, team));
        for (var notice : left) {
            assertEquals(0, notice.view().assets().earned());
            assertEquals(0, notice.view().assets().coins());
        }
        assertEquals(left, right);
        assertEquals(goods, Shop.catalog(right.getLast().view()));
        var again = left.getLast().view().assets();
        assertEquals(Map.of(DUST, BigInteger.valueOf(4), RAW, BigInteger.ONE), again.stock());
        assertEquals(Set.of(DUST), again.shop());
        assertTrue(siege.produced(INGOT, team));
        assertEquals(Set.of(DUST, INGOT), left.getLast().view().assets().shop());
    }

    @Test
    void resumesOneTickBeforeDeliveryAndStoresTheOpeningDuringBattle() {
        start();
        beforeDelivery(siege);
        assertTrue(siege.pauseIfNeeded(List.of()));
        var resumed = reload(siege);
        assertFalse(resumed.runDrill(machine, this, team));
        assertFalse(resumed.deliver(DUST, 4, team));
        assertTrue(resumed.resume(one.id(), resumed.battleId(), team));
        assertFalse(resumed.deliver(DUST, 0, team));
        assertTrue(resumed.view().orElseThrow().assets().shop().isEmpty());
        assertTrue(resumed.advance(resumed.view().orElseThrow().ticksLeft(), team));
        assertTrue(resumed.runDrill(machine, this, team));
        assertEquals(left, right);
        var battle = right.getLast().view();
        assertTrue(Shop.catalog(battle).isEmpty());
        assertEquals(Set.of(DUST), battle.assets().shop());
        assertEquals(battle.assets(), reload(resumed).view().orElseThrow().assets());
        assertEquals(1, resumed.drillAt(machine).orElseThrow().depth());
    }
}
