package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Mode;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
import dev.jayse.everdeep.siege.CoreRepair.Result;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.study;
import static dev.jayse.everdeep.siege.Research.Technology.*;
import static org.junit.jupiter.api.Assertions.*;

class CoreRepairTest {
    private final Cell core = new Cell(-5, 65, 10);
    private final Cell corner = new Cell(-4, 65, 9);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant first = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant second = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final List<Participant> online = List.of(first, second);
    private final UUID token = new UUID(2, 1);
    private final UUID otherToken = new UUID(2, 2);

    private Siege damaged(double health, long coins, Siege.Stage stage) {
        var assets = new BaseAssets(coins, Set.of("iron"), Map.of());
        return new Siege(ZOMBIES, new Siege.View(core, health, Wave.announce(3, 2, core, ZOMBIES), 10, stage,
                Set.of(first.id(), second.id()), Set.of(), 0, Map.of(), WaveRewards.NONE, assets));
    }

    @ParameterizedTest
    @CsvSource({"IRON,100,50,75", "GOLD,200,100,150", "DIAMOND,500,250,375", "COINS,100,50,75"})
    void theFirstModelHasFourIndependentPaymentsAndThreeRates(Payment payment, int full, int battle, int improved) {
        checkRepair(damaged(400, 12, Siege.Stage.PREPARATION), payment, full);
        checkRepair(damaged(400, 12, Siege.Stage.BATTLE), payment, battle);
        checkRepair(afterResearch(false, true), payment, battle);
        checkRepair(afterResearch(true, true), payment, improved);
        checkRepair(afterResearch(true, false), payment, full);
    }

    private Siege afterResearch(boolean fieldRepair, boolean startBattle) {
        // Strong Shell adds 100 before the comparison at 400 health.
        var start = damaged(300, 12, Siege.Stage.PREPARATION).view().orElseThrow();
        var siege = new Siege(ZOMBIES, start, 2, new Siege.History(1, 0, 0, 0, Set.of(), 4), Set.of());
        study(siege, online, STRONG_SHELL);
        study(siege, online, FORTIFICATION);
        if (fieldRepair) study(siege, online, FIELD_REPAIR);
        if (startBattle) assertTrue(siege.advance(start.ticksLeft(), online));
        return siege;
    }

    private void checkRepair(Siege siege, Payment payment, int gain) {
        var before = siege.view().orElseThrow();
        assertEquals(400, before.health());
        var quote = siege.offerRepair(first, corner, token).orElseThrow();
        var menu = Menu.from(quote, before, Mode.OPEN);
        assertEquals(10, menu.terms().coinPrice());
        assertEquals(gain, payment.restores(menu.terms().efficiency()));
        assertEquals(gain, quote.restores(payment));
        var spent = new ArrayList<Payment>();
        assertEquals(Result.REPAIRED, siege.repair(first.id(), token, payment, spent::add, online));
        assertEquals(payment == Payment.COINS ? List.of() : List.of(payment), spent);
        var view = siege.view().orElseThrow();
        assertEquals(400 + gain, view.health());
        assertEquals(payment == Payment.COINS ? 2 : 12, view.assets().coins());
        assertEquals(Set.of("iron"), view.assets().shop());
        assertEquals(view, left.getLast().view());
        assertEquals(left.getLast(), right.getLast());
        assertEquals(Result.CLOSED, siege.repair(first.id(), token, payment, p -> fail(), online));
        assertEquals(view, siege.view().orElseThrow());
    }

    @Test
    void twoPlayersOfferGoldForTheLastFiftyOnlyOneIngotIsSpent() {
        var siege = damaged(950, 0, Siege.Stage.PREPARATION);
        var wallets = new HashMap<>(Map.of(first.id(), Payment.GOLD, second.id(), Payment.GOLD));
        siege.offerRepair(first, core, token).orElseThrow();
        siege.offerRepair(second, corner, otherToken).orElseThrow();
        assertEquals(Result.REPAIRED, siege.repair(first.id(), token, Payment.GOLD,
                payment -> wallets.remove(first.id(), payment), online));
        assertEquals(Result.FULL, siege.repair(second.id(), otherToken, Payment.GOLD,
                payment -> wallets.remove(second.id(), payment), online));
        assertEquals(Map.of(second.id(), Payment.GOLD), wallets);
        assertEquals(1000, left.getLast().view().health());
        assertEquals(left, right);
    }

    @Test
    void aRefusedOrReplayedOrderCannotSpendMaterialsOrCoins() {
        var siege = damaged(400, 9, Siege.Stage.PREPARATION);
        assertTrue(siege.offerRepair(first, new Cell(-3, 65, 10), token).isEmpty());
        siege.offerRepair(first, core, token).orElseThrow();
        assertEquals(Result.CLOSED, siege.repair(second.id(), token, Payment.IRON, p -> fail(), online));
        assertEquals(Result.INSUFFICIENT, siege.repair(first.id(), token, Payment.COINS, p -> fail(), online));
        assertEquals(Result.CLOSED, siege.repair(first.id(), token, Payment.GOLD, p -> fail(), online));
        siege.offerRepair(first, core, otherToken).orElseThrow();
        assertEquals(Result.INSUFFICIENT, siege.repair(first.id(), otherToken, Payment.IRON, p -> false, online));
        assertEquals(9, siege.view().orElseThrow().assets().coins());
        assertEquals(400, siege.view().orElseThrow().health());
    }

    @Test
    void switchToBattleAndDefeatOrDeathInvalidateTheOffer() {
        var siege = damaged(400, 10, Siege.Stage.PREPARATION);
        siege.offerRepair(first, core, token).orElseThrow();
        siege.advance(10, online);
        assertEquals(Result.CLOSED, siege.repair(first.id(), token, Payment.GOLD, p -> fail(), online));
        siege.offerRepair(first, corner, otherToken).orElseThrow();
        siege.defenderDied(first.id());
        assertEquals(Result.CLOSED, siege.repair(first.id(), otherToken, Payment.COINS, p -> fail(), online));
        assertTrue(siege.offerRepair(first, core, token).isEmpty());
        assertTrue(damaged(0, 10, Siege.Stage.BATTLE).offerRepair(second, corner, token).isEmpty());
        assertTrue(damaged(400, 10, Siege.Stage.REWARD).offerRepair(first, core, token).isEmpty());
    }

    @Test
    void refreshingTheOtherOpenMenuShowsTheBalanceWithoutOpeningADismissedMenu() {
        var siege = damaged(400, 10, Siege.Stage.PREPARATION);
        var offer = siege.offerRepair(first, core, token).orElseThrow();
        siege.offerRepair(second, core, otherToken).orElseThrow();
        siege.repair(second.id(), otherToken, Payment.COINS, p -> fail(), online);
        var change = Menu.refresh(offer, left.getLast().view());
        assertEquals(Mode.UPDATE, change.mode());
        assertEquals(token, change.token());
        assertEquals(0, change.coins());
        assertEquals(500, change.health());
        siege.advance(10, online);
        assertEquals(Mode.CLOSE, Menu.refresh(offer, left.getLast().view()).mode());
        siege.closeRepair(first.id());
        assertEquals(Result.CLOSED, siege.repair(first.id(), token, Payment.IRON, p -> fail(), online));
    }

    @Test
    void aLethalStrikePreventsPaymentAndANonlethalStrikeIsAppliedBeforeTheBoostedCap() {
        var enemy = new UUID(1, 3);
        var attack = new CoreAttack(enemy, -4.5, 66.5, 10, ignored -> true);
        var bonus = WaveRewards.Bonus.CORE;
        var rewards = new WaveRewards(Map.of(bonus, 1), bonus, Map.of());
        for (int health : List.of(CoreAttack.DAMAGE, 1100)) {
            var siege = new Siege(ZOMBIES, new Siege.View(core, health, Wave.announce(2, 2, core, ZOMBIES), 0, Siege.Stage.BATTLE,
                    Set.of(first.id(), second.id()), Set.of(), 1, Map.of(enemy, CoreAttack.NEVER_HIT),
                    rewards, new BaseAssets(10, Set.of(), Map.of())));
            siege.offerRepair(first, core, token).orElseThrow();
            assertFalse(siege.strikeCore(20, List.of(attack), online).isEmpty());
            boolean lost = health == CoreAttack.DAMAGE;
            assertEquals(lost ? Result.CLOSED : Result.REPAIRED,
                    siege.repair(first.id(), token, Payment.COINS, p -> fail(), online));
            var view = siege.view().orElseThrow();
            assertEquals(lost ? 0 : 1100, view.health());
            assertEquals(lost ? 10 : 0, view.assets().coins());
            assertEquals(view, left.getLast().view());
            assertEquals(left.getLast(), right.getLast());
        }
    }

    @Test
    void holdingUseAcrossTwoCorePartsCannotReplaceAnOutstandingConfirmation() {
        var siege = damaged(400, 10, Siege.Stage.PREPARATION);
        var opened = siege.offerRepair(first, core, token).orElseThrow();
        siege.offerRepair(first, corner, otherToken);
        assertEquals(opened, siege.repairOffer(first.id()).orElseThrow());
        var spent = new ArrayList<Payment>();
        assertEquals(Result.REPAIRED, siege.repair(first.id(), token, Payment.IRON, spent::add, online));
        assertEquals(Result.CLOSED, siege.repair(first.id(), otherToken, Payment.IRON, spent::add, online));
        assertEquals(List.of(Payment.IRON), spent);
        assertEquals(500, siege.view().orElseThrow().health());
        assertEquals(otherToken, siege.offerRepair(first, corner, otherToken).orElseThrow().token());
    }

    @Test
    void discountsUseTheOriginalPriceAndRoundOnlyTheFinalCostUp() {
        assertEquals(16, CoreRepair.price(17, 1));
        assertEquals(14, CoreRepair.price(17, 2));
        assertEquals(11, CoreRepair.price(15, 3));
        assertEquals(1, CoreRepair.price(1, 1));
        assertEquals(1, CoreRepair.price(17, Integer.MAX_VALUE));
    }

    @Test
    void onlyOneOfTwoOrdersCanSpendTheLastDiscountedPrice() {
        var discount = WaveRewards.Bonus.DISCOUNT;
        var rewards = new WaveRewards(Map.of(discount, 2), discount, Map.of());
        var base = damaged(400, 0, Siege.Stage.PREPARATION).view().orElseThrow();
        int price = CoreRepair.price(base.repairPrice(), 2);
        assertTrue(price > 0 && price < base.repairPrice());
        var siege = new Siege(ZOMBIES, new Siege.View(core, base.health(), base.wave(), 10, base.stage(), Set.of(),
                Set.of(), 0, Map.of(), rewards, base.assets().withCoins(price)));
        siege.unlockRepairDiscount();
        var one = siege.offerRepair(first, core, token).orElseThrow();
        var two = siege.offerRepair(second, corner, otherToken).orElseThrow();
        var before = siege.view().orElseThrow();
        for (var order : List.of(one, two)) {
            var menu = Menu.from(order, before, Mode.OPEN);
            assertEquals(price, menu.coins());
            assertEquals(price, menu.terms().coinPrice());
        }
        assertEquals(Result.REPAIRED, siege.repair(first.id(), token, Payment.COINS, p -> fail(), online));
        assertEquals(Result.INSUFFICIENT, siege.repair(second.id(), otherToken, Payment.COINS, p -> fail(), online));
        assertEquals(0, siege.view().orElseThrow().assets().coins());
        assertEquals(base.health() + one.restores(Payment.COINS), siege.view().orElseThrow().health());
        assertEquals(siege.view().orElseThrow(), right.getLast().view());
        assertEquals(left.getLast(), right.getLast());
    }
}
