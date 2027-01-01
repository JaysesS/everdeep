package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RepairPackets.Buy;
import dev.jayse.everdeep.network.RepairPackets.Pay;
import dev.jayse.everdeep.network.RepairPackets.Receipt;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreRepair;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Shop;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ShopContentionTest {
    private static final String STONE = "minecraft:cobblestone";
    private final Cell core = new Cell(0, 70, 0);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final List<Participant> team = List.of(one, two);
    private final UUID tokenA = new UUID(2, 1);
    private final UUID tokenB = new UUID(2, 2);
    private final Buy stone = new Buy(tokenA, 0, STONE);
    private final Pay repair = new Pay(tokenB, CoreRepair.Payment.COINS.ordinal());
    private final List<Receipt> receipts = new ArrayList<>();
    private final List<CoreRepair.Result> repairs = new ArrayList<>();
    private final List<UUID> received = new ArrayList<>();
    private final SiegeData data = start();

    private SiegeData start() {
        var wave = Wave.announce(2, 2, core, ZOMBIES);
        var assets = new BaseAssets(10, Set.of(), Map.of());
        var view = new Siege.View(core, 400, wave, 1, Siege.Stage.PREPARATION, Set.of(), Set.of(),
                0, Map.of(), WaveRewards.NONE, assets);
        var siege = new Siege(ZOMBIES, view);
        siege.offerRepair(one, core, tokenA, false).orElseThrow();
        siege.offerRepair(two, core, tokenB, false).orElseThrow();
        return new SiegeData(siege);
    }

    private void process() {
        data.repairs.process(data, team, id -> new CoreRepairs.Customer(core::equals,
                new ShopDelivery(new CompoundTag(), new ShopDelivery.Slots() {
                    public boolean consume(CoreRepair.Payment payment) { return fail(); }
                    public boolean fits(Shop.Lot lot) { return true; }
                    public void give(Shop.Lot lot) {
                        assertEquals(new Shop.Lot(STONE, 64, 10), lot);
                        received.add(id);
                    }
                }, () -> {}), receipts::add, repairs::add));
    }

    private void checkShared(double health) {
        var view = data.siege().view().orElseThrow();
        assertEquals(health, view.health());
        assertEquals(0, view.assets().coins());
        assertEquals(10, view.assets().earned());
        assertEquals(view, left.getLast().view());
        assertEquals(left, right);
        assertTrue(data.isDirty());
        var loaded = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES).siege();
        assertEquals(health, loaded.view().orElseThrow().health());
        assertEquals(0, loaded.view().orElseThrow().assets().coins());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void firstModelFirstBuyerGetsTheOnlyPaidBatch(boolean leftFirst) {
        var other = new Buy(tokenB, 0, STONE);
        data.repairs.queue(leftFirst ? one.id() : two.id(), leftFirst ? stone : other);
        data.repairs.queue(leftFirst ? two.id() : one.id(), leftFirst ? other : stone);
        assertTrue(received.isEmpty());
        process();
        assertEquals(List.of(leftFirst ? one.id() : two.id()), received);
        assertEquals(List.of(new Receipt(leftFirst ? tokenA : tokenB, 0, Shop.Result.BOUGHT, 0),
                new Receipt(leftFirst ? tokenB : tokenA, 0, Shop.Result.INSUFFICIENT, 0)), receipts);
        checkShared(400);
    }

    private void compete(boolean repairFirst) {
        if (repairFirst) data.repairs.queue(two.id(), repair);
        data.repairs.queue(one.id(), stone);
        if (!repairFirst) data.repairs.queue(two.id(), repair);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void firstModelRepairAndPurchaseUseTheSameQueue(boolean repairFirst) {
        compete(repairFirst);
        process();
        checkShared(repairFirst ? 500 : 400);
        assertEquals(repairFirst ? List.of() : List.of(one.id()), received);
        assertEquals(List.of(repairFirst ? CoreRepair.Result.REPAIRED : CoreRepair.Result.INSUFFICIENT), repairs);
        assertEquals(List.of(new Receipt(tokenA, 0,
                repairFirst ? Shop.Result.INSUFFICIENT : Shop.Result.BOUGHT, 0)), receipts);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void firstModelBattleStartsBeforeSpendingAndOnlyTheNewCombatRepairApplies(boolean repairFirst) {
        compete(repairFirst);
        assertTrue(data.siege().advance(1, team));
        process();
        assertEquals(List.of(new Receipt(tokenA, 0, Shop.Result.CLOSED, 10)), receipts);
        assertEquals(List.of(CoreRepair.Result.CLOSED), repairs);
        var combat = data.siege().offerRepair(two, core, two.id(), false).orElseThrow();
        data.repairs.queue(one.id(), stone);
        data.repairs.queue(two.id(), new Pay(combat.token(), repair.option()));
        process();
        assertEquals(Shop.Result.CLOSED, receipts.getLast().result());
        assertEquals(CoreRepair.Result.REPAIRED, repairs.getLast());
        assertTrue(received.isEmpty());
        checkShared(450);
    }

    @Test
    void closingAfterBuyingKeepsTheQueuedPurchaseAndAnOldCloseCannotCancelANewOffer() {
        var close = new Pay(tokenA, Pay.CANCEL);
        data.repairs.queue(one.id(), stone);
        data.repairs.queue(one.id(), close);
        data.repairs.queue(one.id(), stone);
        process();
        assertEquals(List.of(one.id()), received);
        assertEquals(List.of(new Receipt(tokenA, 0, Shop.Result.BOUGHT, 0),
                new Receipt(tokenA, 0, Shop.Result.CLOSED, 0)), receipts);
        var fresh = data.siege().offerRepair(one, core, one.id(), false).orElseThrow();
        data.repairs.queue(one.id(), close);
        data.repairs.queue(one.id(), new Pay(tokenA, repair.option()));
        process();
        assertEquals(List.of(CoreRepair.Result.CLOSED), repairs);
        assertEquals(fresh, data.siege().repairOffer(one.id()).orElseThrow());
        checkShared(400);
    }

    @Test
    void logoutCancelsOnlyTheDepartingPlayerAndMalformedPaymentsCannotConsumeTheBalance() {
        data.repairs.queue(one.id(), new Pay(tokenA, Integer.MAX_VALUE));
        data.repairs.queue(one.id(), new Pay(tokenA, Integer.MIN_VALUE));
        compete(true);
        data.repairs.cancel(data, two.id());
        process();
        assertTrue(repairs.isEmpty());
        assertEquals(List.of(one.id()), received);
        checkShared(400);
    }

    @Test
    void anAlreadyClosedMenuStillGetsARefusalOnPhaseChange() {
        compete(true);
        assertTrue(data.siege().advance(1, team));
        data.siege().closeRepair(one.id());
        data.siege().closeRepair(two.id());
        process();
        assertEquals(List.of(CoreRepair.Result.CLOSED), repairs);
        assertEquals(List.of(new Receipt(tokenA, 0, Shop.Result.CLOSED, 10)), receipts);
        assertTrue(received.isEmpty());
        assertFalse(data.isDirty());
    }

    @Test
    void refusalInChatIncludesTheBalanceAfterTheWinningPurchase() {
        compete(false);
        process();
        var reply = CoreRepairs.refusal(repairs.getFirst(), data.siege());
        var reason = assertInstanceOf(TranslatableContents.class, reply.getContents());
        assertEquals("everdeep.repair.insufficient", reason.getKey());
        var status = assertInstanceOf(TranslatableContents.class, reply.getSiblings().getLast().getContents());
        assertEquals("everdeep.repair.status", status.getKey());
        assertArrayEquals(new Object[] {400.0, 1000.0, 0L}, status.getArgs());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void anotherUseInTheSameTickOpensAFreshWindowAfterQueuedClose(boolean buying) {
        Runnable open = () -> data.siege().offerRepair(one, core, one.id(), false).orElseThrow();
        data.repairs.open(data, one.id(), () -> fail("holding use cannot replace a live menu"));
        if (buying) data.repairs.queue(one.id(), stone);
        data.repairs.queue(one.id(), new Pay(tokenA, Pay.CANCEL));
        data.repairs.open(data, one.id(), open);
        process();
        assertEquals(one.id(), data.siege().repairOffer(one.id()).orElseThrow().token());
        assertEquals(buying ? List.of(one.id()) : List.of(), received);
        assertEquals(buying ? 0 : 10, data.siege().view().orElseThrow().assets().coins());
    }

    @Test
    void anotherUseAfterSubmittingRepairAlsoOpensANewMenu() {
        data.repairs.queue(two.id(), repair);
        data.repairs.open(data, two.id(), () -> data.siege().offerRepair(two, core, two.id(), false).orElseThrow());
        process();
        checkShared(500);
        assertEquals(two.id(), data.siege().repairOffer(two.id()).orElseThrow().token());
    }
}
