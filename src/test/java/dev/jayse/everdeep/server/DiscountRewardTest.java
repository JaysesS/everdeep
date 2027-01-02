package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Mode;
import dev.jayse.everdeep.network.RewardPackets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
import dev.jayse.everdeep.siege.CoreRepair.Result;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.PermanentRewards.Reward;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards.Bonus;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.finishRewards;
import static dev.jayse.everdeep.siege.TestWaves.study;
import static dev.jayse.everdeep.siege.Research.Technology.*;
import static org.junit.jupiter.api.Assertions.*;

class DiscountRewardTest {
    private final Cell core = new Cell(0, 68, 0);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant first = new Participant(new UUID(1, 1), OVERWORLD, true, false, left::add);
    private final Participant second = new Participant(new UUID(1, 2), OVERWORLD, true, false, right::add);
    private final List<Participant> team = List.of(first, second);
    private final Wave.Planner planner = new Wave.Planner(n -> 0, c -> c, (x, z) -> true, c -> null, n -> n - 1, n -> n - 1);
    private long nextToken;
    private Siege siege = new Siege(planner, Siege.View.preparation(core, 100, Wave.announce(1, 2, core, planner)));

    private Siege.View view() {
        return siege.view().orElseThrow();
    }

    private void start() {
        if (siege.expeditions().changing()) {
            assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        }
        assertTrue(siege.advance(view().ticksLeft(), team));
    }

    private void choose(Bonus reward) {
        start();
        int wave = view().wave().number();
        while (view().remaining() > 0) {
            assertTrue(siege.deploy(group -> new UUID(100L + wave, view().deployed() + 1)));
            for (var enemy : view().enemies()) assertTrue(siege.enemyDied(enemy, team));
        }
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertTrue(view().rewards().options().contains(Bonus.DISCOUNT));
        int price = view().repairPrice();
        assertTrue(siege.vote(wave, first.id(), reward, team, n -> fail()));
        assertEquals(price, view().repairPrice());
        assertTrue(siege.vote(wave, second.id(), reward, team, n -> fail()));
        assertEquals(Siege.Stage.PREPARATION, view().stage());
    }

    private void reload() {
        siege = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null), planner).siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.resume(first.id(), siege.battleId(), team));
    }

    private Menu open(Participant player) {
        var offer = siege.offerRepair(player, core, new UUID(3, ++nextToken)).orElseThrow();
        return Menu.from(offer, view(), Mode.OPEN);
    }

    private void payDisplayedPrice() {
        var buyer = open(first);
        var ally = open(second);
        long coins = view().assets().coins();
        assertEquals(coins, buyer.coins());
        assertEquals(coins, ally.coins());
        assertEquals(view().repairPrice(), buyer.terms().coinPrice());
        assertEquals(buyer.terms().coinPrice(), ally.terms().coinPrice());
        long expected = coins - buyer.terms().coinPrice();
        var earned = view().assets().earned();
        var health = Math.min(view().maxHealth(), view().health() + Payment.COINS.restores(buyer.terms().efficiency()));
        assertEquals(Result.REPAIRED, siege.repair(first.id(), buyer.token(), Payment.COINS, p -> fail(), team));
        assertEquals(Result.CLOSED, siege.repair(first.id(), buyer.token(), Payment.COINS, p -> fail(), team));
        assertEquals(expected, view().assets().coins());
        assertEquals(earned, view().assets().earned());
        assertEquals(health, view().health());
        assertEquals(view(), left.getLast().view());
        assertEquals(view(), right.getLast().view());
        var update = Menu.refresh(siege.repairOffer(second.id()).orElseThrow(), right.getLast().view());
        assertEquals(Mode.UPDATE, update.mode());
        assertEquals(expected, update.coins());
        assertEquals(ally.terms(), update.terms());
    }

    @Test
    void firstModelChargesTenUntilChosenAndNeverLessThanOne() {
        assertEquals(10, open(first).terms().coinPrice());
        siege.unlockRepairDiscount();
        assertEquals(10, open(second).terms().coinPrice());
        choose(Bonus.WALL);
        assertEquals(10, view().repairPrice());
        payDisplayedPrice();
        for (int price : new int[]{9, 8, 7, 6, 5, 4, 3, 2, 1, 1, 1}) {
            choose(Bonus.DISCOUNT);
            assertEquals(price, view().repairPrice());
            if (price == 9 || price == 8 || price == 1) payDisplayedPrice();
        }
    }

    @Test
    void firstModelFieldRepairsKeepTheVotedPriceAndApplyTheCombatRateAfterReload() {
        siege = new Siege(planner, view(), 2, new Siege.History(1, 0, 0, 0, Set.of(), 4), Set.of());
        siege.unlockRepairDiscount();
        choose(Bonus.DISCOUNT);
        assertEquals(9, view().repairPrice());
        for (var tech : List.of(FORTIFICATION, STRONG_SHELL, FIELD_REPAIR)) study(siege, team, tech);
        start();
        reload();
        var menu = open(first);
        assertEquals(9, menu.terms().coinPrice());
        assertEquals(75, menu.terms().efficiency());
        payDisplayedPrice();
        assertEquals(menu.health() + 75, view().health());
        assertEquals(menu.coins() - 9, view().assets().coins());
    }

    @Test
    void teamPaysTheSameReducedPriceAfterLoadingPreparationAndBattle() {
        siege.unlockRepairDiscount();
        int base = view().repairPrice();
        choose(Bonus.DISCOUNT);
        choose(Bonus.DISCOUNT);
        int price = view().repairPrice();
        assertTrue(price < base);
        reload();
        assertEquals(price, view().repairPrice());
        payDisplayedPrice();
        start();
        reload();
        assertEquals(price, view().repairPrice());
        payDisplayedPrice();
    }

    @ParameterizedTest
    @EnumSource(value = Payment.class, mode = EnumSource.Mode.EXCLUDE, names = "COINS")
    void theSameSingleMaterialRestoresItsFullAmount(Payment payment) {
        siege.unlockRepairDiscount();
        choose(Bonus.DISCOUNT);
        choose(Bonus.DISCOUNT);
        var menu = open(first);
        var spent = new ArrayList<Payment>();
        assertEquals(Result.REPAIRED, siege.repair(first.id(), menu.token(), payment, spent::add, team));
        assertEquals(List.of(payment), spent);
        assertEquals(menu.coins(), view().assets().coins());
        assertEquals(menu.health() + payment.restores(100), view().health());
        assertEquals(view(), left.getLast().view());
        assertEquals(view(), right.getLast().view());
    }

    @Test
    void scenario18AWorldUnlockMakesTheDiscountAvailableButTheTeamMustWinItAgain() {
        var solo = List.of(first);
        siege = new Siege(planner, Siege.View.preparation(core, 1000, Wave.announce(6, 1, core, planner)));
        int base = view().repairPrice();
        assertFalse(siege.repairDiscountUnlocked());
        assertTrue(siege.advance(view().ticksLeft(), solo));
        assertTrue(siege.defenderDied(first));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(solo));
        var permanent = RewardPackets.permanent(siege, 6, first.id(), true);
        int unlock = permanent.options().indexOf(Reward.DISCOUNT.name());
        assertTrue(unlock >= 0);
        assertEquals("everdeep.permanent.discount.info", permanent.description(unlock));
        var request = permanent.vote(unlock);
        assertTrue(siege.votePermanent(request.ballot(), request.wave(), request.round(), first.id(),
                request.option(), request.number(), solo, n -> fail()));
        assertTrue(siege.repairDiscountUnlocked());
        assertTrue(right.isEmpty());
        rebuild(solo);
        assertTrue(siege.onJoin(second, team));
        assertEquals(base, open(second).terms().coinPrice());
        int reduced = winAndVoteForDiscount(base);
        assertTrue(reduced < base);
        payDisplayedPrice();

        start();
        for (var member : team) assertTrue(siege.defenderDied(member));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        assertFalse(siege.permanent().options().contains(Reward.DISCOUNT));
        rebuild(team);
        assertTrue(siege.repairDiscountUnlocked());
        assertEquals(base, open(first).terms().coinPrice());
        assertEquals(base, open(second).terms().coinPrice());
        assertEquals(reduced, winAndVoteForDiscount(base));
    }

    private int winAndVoteForDiscount(int base) {
        start();
        assertTrue(siege.deploy(group -> new UUID(siege.battleId(), view().deployed() + 1)));
        var attacks = view().enemies().stream().map(id -> new CoreAttack(id, 3.5, 69, 0.5, part -> true)).toList();
        assertFalse(siege.strikeCore(20, attacks, team).isEmpty());
        for (var enemy : view().enemies()) assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var packets = new ArrayList<RewardPackets.Choice>();
        RewardPackets.update(first.id(), siege.battleId(), left.getLast().view(), true, packets::add);
        RewardPackets.update(second.id(), siege.battleId(), right.getLast().view(), true, packets::add);
        assertEquals(2, packets.size());
        assertEquals(packets.getFirst(), packets.getLast());
        var choice = packets.getFirst();
        assertEquals(3, Set.copyOf(choice.options()).size());
        int discount = choice.options().indexOf(Bonus.DISCOUNT.name());
        assertTrue(discount >= 0);
        assertEquals("everdeep.reward.discount", choice.description(discount));
        assertEquals(base, view().repairPrice());
        var vote = choice.vote(discount);
        assertTrue(siege.vote(vote.ballot(), vote.wave(), second.id(), vote.option(), vote.number(), team, n -> fail()));
        assertEquals(base, view().repairPrice());
        assertTrue(siege.vote(vote.ballot(), vote.wave(), first.id(), vote.option(), vote.number(), team, n -> fail()));
        assertEquals(1, view().rewards().count(Bonus.DISCOUNT));
        assertEquals(open(first).terms(), open(second).terms());
        return open(second).terms().coinPrice();
    }

    private void rebuild(List<Participant> present) {
        siege = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null), planner).siege();
        for (var member : present) {
            assertTrue(siege.returnAfterDefeat(member.id(), null, core,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        }
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        var target = new Siege.Target(core, new Cell(0, 67, 0));
        finishRewards(siege, present);
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        }, present));
    }

    @Test
    void defeatKeepsTheOptionButResetsThePriceAndRejectsAnOldPayment() {
        siege.unlockRepairDiscount();
        int base = view().repairPrice();
        choose(Bonus.DISCOUNT);
        start();
        var old = open(first);
        assertTrue(old.terms().coinPrice() < base);
        for (var member : team) assertTrue(siege.defenderDied(member));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        rebuild(team);
        assertTrue(siege.repairDiscountUnlocked());
        assertEquals(Result.CLOSED, siege.repair(first.id(), old.token(), Payment.COINS, p -> fail(), team));
        assertEquals(base, open(second).terms().coinPrice());
        choose(Bonus.DISCOUNT);
        assertEquals(old.terms().coinPrice(), open(second).terms().coinPrice());
    }
}
