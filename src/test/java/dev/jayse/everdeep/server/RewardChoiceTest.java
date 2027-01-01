package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RewardPackets;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import dev.jayse.everdeep.siege.WaveRewards.Bonus;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntUnaryOperator;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.onFlatGround;
import static dev.jayse.everdeep.siege.WaveRewards.Bonus.*;
import static org.junit.jupiter.api.Assertions.*;

class RewardChoiceTest {
    private final Cell core = new Cell(0, 70, 0);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.END, true, false, right::add);
    private final List<Participant> team = List.of(one, two);

    private Siege victory(boolean discount, IntUnaryOperator draws) {
        var wave = new Wave(2, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
        var battle = new Siege.View(core, 800, wave, 0, Siege.Stage.BATTLE, Set.of(one.id(), two.id()),
                Set.of(), wave.count(), Map.of(), WaveRewards.NONE, BaseAssets.EMPTY);
        var planner = new Wave.Planner(n -> 0, c -> c, (x, z) -> true, c -> null, n -> n - 1, draws);
        var siege = new Siege(planner, battle, 9);
        if (discount) siege.unlockRepairDiscount();
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertEquals(Siege.Stage.REWARD, siege.view().orElseThrow().stage());
        return siege;
    }

    private Siege draw(boolean discount, int first, int second, int third) {
        var indices = new ArrayDeque<>(List.of(first, second, third));
        return victory(discount, bound -> indices.isEmpty() ? 0 : indices.removeFirst());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void everyOrderedTripleOfUnlockedBonusesIsEquallyLikely(boolean discount) {
        var available = new HashSet<>(Set.of(CORE, HEART, DAMAGE, WALL));
        if (discount) available.add(DISCOUNT);
        int n = available.size();
        var chances = new HashMap<List<Bonus>, Double>();
        for (int a = 0; a < n; a++) {
            for (int b = 0; b < n - 1; b++) {
                for (int c = 0; c < n - 2; c++) {
                    var indices = new ArrayDeque<>(List.of(a, b, c));
                    var siege = victory(discount, bound -> {
                        assertEquals(n - 3 + indices.size(), bound);
                        return indices.removeFirst();
                    });
                    var options = siege.view().orElseThrow().rewards().options();
                    assertEquals(3, options.size());
                    assertEquals(3, Set.copyOf(options).size());
                    assertTrue(available.containsAll(options));
                    chances.merge(options, 1.0 / (n * (n - 1) * (n - 2)), Double::sum);
                }
            }
        }
        assertEquals(n * (n - 1) * (n - 2), chances.size());
        for (var option : available) {
            double chance = chances.entrySet().stream().filter(e -> e.getKey().contains(option))
                    .mapToDouble(Map.Entry::getValue).sum();
            assertEquals(3.0 / n, chance, 1e-10);
        }
    }

    @Test
    void hiddenBonusesAreRejectedAndTheDrawSurvivesLoading() {
        var siege = draw(false, 3, 1, 1);
        var options = left.getLast().view().rewards().options();
        assertEquals(List.of(WALL, HEART, DAMAGE), options);
        assertEquals(left, right);
        assertFalse(siege.vote(2, one.id(), CORE, team, n -> fail()));
        assertFalse(siege.vote(2, one.id(), DISCOUNT, team, n -> fail()));
        var reloaded = reload(siege);
        assertEquals(options, reloaded.view().orElseThrow().rewards().options());
        assertTrue(reloaded.vote(2, one.id(), WALL, team, n -> fail()));
        assertTrue(reloaded.vote(2, two.id(), WALL, team, n -> fail()));
        assertEquals(1, reloaded.view().orElseThrow().rewards().count(WALL));
    }

    private Siege reload(Siege siege) {
        var tag = new SiegeData(siege).save(new CompoundTag(), null);
        return SiegeData.load(tag, ZOMBIES).siege();
    }

    private RewardPackets.Choice packet(Siege siege, Participant member) {
        var packets = new ArrayList<RewardPackets.Choice>();
        RewardPackets.update(member.id(), siege.battleId(), siege.view().orElseThrow(), true, packets::add);
        return packets.getFirst();
    }

    private boolean vote(Siege siege, Participant member, Bonus option, IntUnaryOperator draw) {
        var choice = packet(siege, member);
        var request = choice.vote(choice.options().indexOf(option.name()));
        return siege.vote(request.ballot(), request.wave(), member.id(), request.option(), request.number(), team, draw);
    }

    private void result(Siege siege, Bonus winner) {
        var view = siege.view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, view.stage());
        assertEquals(3, view.wave().number());
        assertEquals(view.wave().preparationTicks(), view.ticksLeft());
        assertEquals(Map.of(winner, 1), view.rewards().earned());
        assertEquals(winner, view.rewards().last());
        assertEquals(left, right);
        assertEquals(1, left.stream().filter(Participant.Notice::rewardResult).count());
        assertEquals(view, left.getLast().view());
        var restored = reload(siege);
        restored.advanceVote(1200, team, n -> fail());
        assertFalse(restored.vote(2, one.id(), winner, team, n -> fail()));
        assertEquals(view, restored.view().orElseThrow());
        assertEquals(1, right.stream().filter(Participant.Notice::rewardResult).count());
    }

    @Test
    void firstModelEveryoneGetsAHeartAtSecondNineAcrossDimensionsAndRestart() {
        var siege = draw(true, 4, 3, 1);
        var shown = packet(siege, one);
        assertEquals(List.of("DISCOUNT", "WALL", "HEART"), shown.options());
        assertEquals(60, shown.seconds());
        assertEquals(shown, packet(siege, two));
        assertFalse(siege.vote(shown.ballot() - 1, 2, one.id(), 2, 1, team, n -> fail()));
        assertFalse(siege.vote(shown.ballot(), 2, one.id(), -1, 1, team, n -> fail()));
        assertFalse(siege.vote(shown.ballot(), 2, one.id(), 3, 1, team, n -> fail()));
        siege.advanceVote(100, team, n -> fail());
        assertTrue(vote(siege, one, HEART, n -> fail()));
        var first = packet(siege, one);
        var other = packet(siege, two);
        assertEquals(55, first.seconds());
        assertEquals(first.seconds(), other.seconds());
        assertEquals(2, first.selected());
        assertEquals(-1, other.selected());
        siege = reload(siege);
        assertTrue(siege.repairDiscountUnlocked());
        assertEquals(first, packet(siege, one));
        assertEquals(other, packet(siege, two));
        siege.advanceVote(80, team, n -> fail());
        assertEquals(51, packet(siege, one).seconds());
        assertTrue(vote(siege, two, HEART, n -> fail()));
        result(siege, HEART);
        for (var member : team) {
            var view = siege.view().orElseThrow();
            var health = view.applyHearts(member.id(), 17, 0, 0, true).orElseThrow();
            assertEquals(new WaveRewards.Health(19, 2), health);
            assertTrue(view.applyHearts(member.id(), 19, 2, 2, true).isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void splitVotesChooseOnlyBetweenTheTiedLeaders(int outcome) {
        var siege = draw(false, 3, 0, 0);
        siege.advanceVote(100, team, n -> fail());
        assertTrue(vote(siege, one, HEART, n -> fail()));
        siege.advanceVote(80, team, n -> fail());
        var draws = new ArrayList<Integer>();
        assertTrue(vote(siege, two, WALL, n -> {
            draws.add(n);
            return outcome;
        }));
        assertEquals(List.of(2), draws);
        result(siege, outcome == 0 ? WALL : HEART);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 1, 2})
    void aSingleVoteWinsAtSixtySecondsAndNoVotesDrawFromTheShownOptions(int outcome) {
        var siege = draw(true, 1, 3, 2);
        var shown = siege.view().orElseThrow().rewards().options();
        siege.advanceVote(100, team, n -> fail());
        if (outcome < 0) assertTrue(vote(siege, two, HEART, n -> fail()));
        siege.advanceVote(1099, team, n -> fail());
        assertEquals(1, packet(siege, one).seconds());
        assertEquals(1, packet(siege, two).seconds());
        var draws = new ArrayList<Integer>();
        siege.advanceVote(1, team, n -> {
            draws.add(n);
            return outcome;
        });
        assertEquals(outcome < 0 ? List.of() : List.of(3), draws);
        result(siege, outcome < 0 ? HEART : shown.get(outcome));
    }

    @Test
    void format21KeepsTheOriginalThreeButtonsAndTheVoteAlreadyCast() {
        var siege = draw(false, 0, 0, 0);
        siege.advanceVote(100, team, n -> fail());
        assertTrue(vote(siege, one, HEART, n -> fail()));
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        saved.putInt("format", 21);
        saved.remove("rewardOptions");
        saved.remove("voteNumbers");
        saved.remove("repairDiscountUnlocked");
        var restored = SiegeData.load(saved, onFlatGround(n -> n - 1)).siege();
        var shown = packet(restored, one);
        assertEquals(List.of("CORE", "HEART", "DAMAGE"), shown.options());
        assertEquals(1, shown.selected());
        assertEquals(2, shown.vote(0).number());
        assertEquals(55, shown.seconds());
        assertFalse(restored.repairDiscountUnlocked());
    }

    @Test
    void twoRecipientsShareASavedChoiceAndTheTieIsRecordedBeforePublication() {
        var siege = draw(false, 3, 0, 1);
        var data = new SiegeData(siege);
        var saved = new ArrayList<CompoundTag>();
        Runnable checkpoint = () -> saved.add(data.save(new CompoundTag(), null));
        for (var notices : List.of(left, right)) data.beforeRewardNotice(notices.getLast(), checkpoint);
        assertEquals(1, saved.size());
        var opened = SiegeData.load(saved.getFirst(), ZOMBIES).siege();
        assertEquals(packet(siege, two), packet(opened, two));
        assertTrue(vote(siege, one, WALL, n -> fail()));
        for (var notices : List.of(left, right)) data.beforeRewardNotice(notices.getLast(), checkpoint);
        assertEquals(2, saved.size());
        assertEquals(packet(siege, one), packet(SiegeData.load(saved.getLast(), ZOMBIES).siege(), one));
        assertTrue(vote(siege, two, DAMAGE, n -> 1));
        for (var notices : List.of(left, right)) data.beforeRewardNotice(notices.getLast(), checkpoint);
        assertEquals(3, saved.size());
        var restored = SiegeData.load(saved.getLast(), ZOMBIES).siege();
        assertEquals(Map.of(DAMAGE, 1), restored.view().orElseThrow().rewards().earned());
        restored.advanceVote(1200, team, n -> fail());
        assertEquals(siege.view(), restored.view());
    }
}
