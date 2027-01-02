package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RewardPackets.Choice;
import dev.jayse.everdeep.network.RewardPackets.Vote;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.PermanentRewards;
import dev.jayse.everdeep.siege.PermanentRewards.Reward;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntUnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.PermanentRewards.Reward.*;
import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class PermanentRewardTest {
    private final Cell core = new Cell(0, 68, 0);
    private final List<CompoundTag> checkpoints = new ArrayList<>();
    private SiegeData data;
    private final Player one = new Player(1, OVERWORLD);
    private final Player two = new Player(2, MINING);
    private final List<Participant> team = List.of(one.member, two.member);

    private final class Player {
        final Set<ResourceLocation> recipes = new HashSet<>();
        final List<Component> chat = new ArrayList<>();
        final List<Component> banners = new ArrayList<>();
        final List<Choice> ballots = new ArrayList<>();
        final Participant member;
        boolean spectator;
        Runnable syncMode = () -> {};

        Player(int id, Siege.Dimension world) {
            var display = new SiegeDisplay(banners::add, chat::add, ballots::add, c -> {});
            member = new Participant(new UUID(1, id), world, true, false, notice -> {
                data.beforeRewardNotice(notice, () -> checkpoints.add(data.save(new CompoundTag(), null)));
                if (RecipeAccess.refreshAfter(notice)) refreshRecipes();
                display.deliver(data, notice, this::current, syncMode, () -> {}, () -> {});
            });
        }

        void refreshRecipes() {
            RecipeAccess.sync(data.siege(), recipes::contains, recipes::addAll, recipes::removeAll);
        }

        Participant current() {
            return spectator ? new Participant(member.id(), member.dimension(), true, true, member.receive()) : member;
        }

        void arrive(boolean cancelled) {
            assertTrue(data.siege().returnAfterDefeat(member.id(), null, core,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
            DefeatReturn.arrived(data, () -> spectator = cancelled, this::current, PermanentRewardTest.this::online);
        }

        void watch(boolean value) {
            spectator = value;
            data.waitingMode.changed(current(), new CompoundTag(), online());
        }

        Choice choice() { return ballots.getLast(); }
    }

    private List<Participant> online() {
        return List.of(one.current(), two.current());
    }

    private Siege lose(int cleared) {
        return lose(cleared, Set.of(), Set.of());
    }

    private Siege lose(int cleared, Set<Integer> defeated, Set<Reward> known) {
        var wave = Wave.announce(cleared + 1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        siege.restoreDefeatedBosses(defeated);
        siege.restorePermanent(new PermanentRewards(known, List.of(), 0, java.util.Map.of(), List.of(), 0));
        data = new SiegeData(siege);
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        for (var member : team) assertTrue(siege.defenderDied(member.id()));
        long before = siege.battleId();
        assertEquals(Siege.Outcome.DEFEAT, data.finishBattle(before, team, p -> {}, (p, assets) -> {}));
        assertEquals(Siege.Outcome.UNDECIDED, data.finishBattle(before, team, p -> fail(), (p, assets) -> fail()));
        return siege;
    }

    private boolean vote(Player player, Vote vote, IntUnaryOperator draw) {
        return data.siege().votePermanent(vote.ballot(), vote.wave(), vote.round(), player.member.id(),
                vote.option(), vote.number(), team, draw);
    }

    private Siege reload() {
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        return data.siege();
    }

    @ParameterizedTest
    @CsvSource({"0,2", "4,2", "5,3", "9,3", "10,4"})
    void firstModelExpandsTheOfferWithClearedWaves(int cleared, int width) {
        var siege = lose(cleared);
        assertEquals(1, siege.history().researchPoints());
        assertEquals(one.choice(), two.choice());
        assertTrue(one.choice().open());
        assertEquals(60, one.choice().seconds());
        assertEquals(1, one.choice().round());
        assertEquals(List.of("POINTS", "CROSSBOW_TURRET", "DISCOUNT", "STONE_LAUNCHER").subList(0, width),
                one.choice().options());
        assertEquals(1, checkpoints.size());
        var saved = SiegeData.load(checkpoints.getFirst(), ZOMBIES).siege();
        assertEquals(siege.permanent(), saved.permanent());
        assertEquals(1, saved.history().researchPoints());
    }

    @Test
    void theFirstReturningVoterReceivesJustTheSettledResult() {
        var siege = lose(0);
        assertTrue(vote(one, one.choice().vote(0), n -> fail()));
        siege.disconnected(one.member, List.of(two.member));
        siege.disconnected(two.member, List.of());
        siege = reload();
        one.ballots.clear();
        one.chat.clear();
        data.onJoin(one.member, List.of(one.member));
        assertEquals(3, siege.history().researchPoints());
        assertEquals(List.of(Choice.closed(siege.battleId(), 1)), one.ballots);
        assertEquals(1, one.chat.stream().filter(Component.translatable("everdeep.permanent.result",
                Component.translatable("everdeep.permanent.points"), 3L)::equals).count());
        assertFalse(siege.permanent().open());
        assertEquals(3, reload().history().researchPoints());
    }

    @Test
    void respawnUpdatesTheExistingChoiceWithoutOpeningItAgain() {
        var siege = lose(0);
        assertTrue(vote(one, one.choice().vote(1), n -> fail()));
        siege.advancePermanent(40, team, n -> fail());
        var update = one.choice();
        assertFalse(update.open());
        assertEquals(1, update.selected());
        one.ballots.clear();
        one.chat.clear();
        siege.respawn(one.member, team);
        assertEquals(List.of(update), one.ballots);
        assertFalse(one.chat.contains(Component.translatable("everdeep.permanent.guaranteed")));
        assertEquals(1, siege.history().researchPoints());
    }

    @Test
    void previousSaveKeepsItsDiscountWithoutIssuingAnotherDefeatChoice() {
        lose(0);
        var tag = data.save(new CompoundTag(), null);
        tag.putInt("format", 25);
        tag.remove("permanent");
        tag.putBoolean("repairDiscountUnlocked", true);
        tag.putLong("researchPoints", 12L);
        data = SiegeData.load(tag, ZOMBIES);
        one.ballots.clear();
        data.onJoin(one.member, List.of(one.member));
        assertTrue(one.ballots.isEmpty());
        assertTrue(data.siege().repairDiscountUnlocked());
        assertEquals(12L, data.siege().history().researchPoints());
        assertTrue(reload().repairDiscountUnlocked());
    }

    @Test
    void firstModelScenario18TheTeamChoosesThreeTimesAndNeverReopensTheSameRecipe() {
        var siege = lose(20, Set.of(10, 20), Set.of());
        assertEquals(1, siege.history().researchPoints());
        assertEquals(3, one.choice().total());
        assertEquals(1, one.choice().round());
        var stale = one.choice().vote(1);
        choose(CROSSBOW_TURRET);
        assertEquals(2, one.choice().round());
        assertEquals(-1, two.choice().selected());
        assertEquals(60, two.choice().seconds());
        assertEquals(List.of("POINTS", "DISCOUNT", "STONE_LAUNCHER", "PISTON_PUSHER"), one.choice().options());
        assertFalse(vote(one, stale, n -> fail()));
        choose(POINTS);
        assertEquals(3, one.choice().round());
        assertEquals(3, siege.history().researchPoints());
        assertFalse(one.choice().options().contains("CROSSBOW_TURRET"));
        choose(DISCOUNT);
        assertEquals(3, siege.history().researchPoints());
        assertTrue(one.choice().options().isEmpty());
        assertEquals(one.chat.getLast(), two.chat.getLast());
        var awards = Component.translatable("block.everdeep.crossbow_turret")
                .append(", ").append(Component.translatable("everdeep.permanent.points"))
                .append(", ").append(Component.translatable("everdeep.reward.discount.title"));
        assertEquals(Component.translatable("everdeep.permanent.result", awards, 3L), one.chat.getLast());
        assertRespawnsKeepResultWithoutAnnouncingAnotherPoint(siege, awards, 3L);
        assertEquals(List.of(CROSSBOW_TURRET, POINTS, DISCOUNT), reload().permanent().granted());
        assertEquals(3, data.siege().history().researchPoints());
        assertEquals(Set.of(CROSSBOW_TURRET, DISCOUNT), data.siege().permanent().unlocked());
    }

    @Test
    void changingTheRosterMayStartTheNextRoundOnlyOnce() {
        var siege = lose(20, Set.of(10, 20), Set.of());
        one.arrive(false);
        two.arrive(false);
        assertTrue(vote(one, one.choice().vote(1), n -> fail()));
        two.ballots.clear();
        two.watch(true);
        assertEquals(2, one.choice().round());
        assertEquals(List.of(Choice.closed(siege.battleId(), 21)), two.ballots);
        assertEquals(one.chat.getLast(), two.chat.getLast());
        two.watch(false);
        assertEquals(one.choice().options(), two.choice().options());
        assertEquals(2, two.choice().round());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 21})
    void respawnThatSettlesAChoiceShowsTheResultAndOnlyTheNextButtons(int wave) {
        var siege = wave == 1 ? lose(0) : lose(20, Set.of(10, 20), Set.of());
        assertTrue(vote(one, one.choice().vote(1), n -> fail()));
        one.arrive(true);
        siege.disconnected(two.member, List.of(one.current()));
        one.spectator = false;
        one.ballots.clear();
        one.chat.clear();
        one.banners.clear();
        siege.respawn(one.current(), List.of(one.current()));
        assertEquals(List.of(CROSSBOW_TURRET), siege.permanent().granted());
        assertEquals(1, one.ballots.size());
        if (wave == 1) assertEquals(Choice.closed(siege.battleId(), wave), one.choice());
        else {
            assertEquals(2, one.choice().round());
            assertFalse(one.choice().options().contains(CROSSBOW_TURRET.name()));
            assertEquals(-1, one.choice().selected());
        }
        var outcome = SiegeMessages.phase(siege.lastDefeat().orElseThrow(), one.member.id());
        assertEquals(Set.of(ResourceLocation.parse("everdeep:crossbow_turret")), one.recipes);
        var progress = Component.translatable("everdeep.boss.progress", wave == 1 ? 0 : 2, siege.history().researchPoints());
        var result = Component.translatable("everdeep.permanent.result",
                Component.translatable("block.everdeep.crossbow_turret"), siege.history().researchPoints());
        assertEquals(List.of(outcome, progress, result), one.chat);
        assertEquals(List.of(outcome), one.banners);
    }

    @Test
    void unfinishedSingleChoiceSaveIncludesTheRecordedBossesWithoutAnotherGuarantee() {
        lose(20, Set.of(10, 20), Set.of());
        assertTrue(vote(one, one.choice().vote(1), n -> fail()));
        var tag = data.save(new CompoundTag(), null);
        tag.putInt("format", 26);
        var saved = tag.getCompound("permanent");
        saved.remove("total");
        saved.remove("granted");
        data = SiegeData.load(tag, ZOMBIES);
        data.onJoin(two.member, team);
        assertEquals(3, two.choice().total());
        assertTrue(vote(two, two.choice().vote(1), n -> fail()));
        assertEquals(2, one.choice().round());
        assertEquals(1, reload().history().researchPoints());
    }

    @Test
    void previousSaveWithOnlyPointsFinishesAllChoicesOnce() {
        var known = java.util.EnumSet.complementOf(java.util.EnumSet.of(POINTS));
        lose(20, Set.of(10, 20), known);
        var tag = data.save(new CompoundTag(), null);
        tag.putInt("format", 26);
        tag.putLong("researchPoints", 1L);
        var saved = tag.getCompound("permanent");
        saved.remove("total");
        saved.remove("granted");
        saved.putInt("ticks", 53);
        var offered = new net.minecraft.nbt.ListTag();
        offered.add(net.minecraft.nbt.StringTag.valueOf(POINTS.name()));
        saved.put("options", offered);
        data = SiegeData.load(tag, ZOMBIES);
        assertFalse(data.siege().permanent().open());
        assertEquals(List.of(POINTS, POINTS, POINTS), data.siege().permanent().granted());
        assertEquals(7, reload().history().researchPoints());

        saved.remove("ticks");
        saved.remove("options");
        saved.putString("result", POINTS.name());
        tag.putLong("researchPoints", 3L);
        data = SiegeData.load(tag, ZOMBIES);
        assertEquals(List.of(POINTS), data.siege().permanent().granted());
        assertEquals(3L, reload().history().researchPoints());
    }

    private void choose(Reward reward) {
        assertEquals(one.choice(), two.choice());
        int index = one.choice().options().indexOf(reward.name());
        assertTrue(index >= 0);
        assertTrue(vote(one, one.choice().vote(index), n -> fail()));
        assertTrue(vote(two, two.choice().vote(index), n -> fail()));
    }

    @Test
    void lastRecipeLeavesOnlyPointsAndPaysEveryRemainingChoiceImmediately() {
        var known = java.util.EnumSet.complementOf(java.util.EnumSet.of(POINTS, MASTER_TALISMAN));
        var siege = lose(20, Set.of(10, 20), known);
        assertEquals(List.of("POINTS", "MASTER_TALISMAN"), one.choice().options());
        choose(MASTER_TALISMAN);
        assertEquals(List.of(MASTER_TALISMAN, POINTS, POINTS), siege.permanent().granted());
        assertTrue(one.choice().options().isEmpty());
        assertTrue(two.choice().options().isEmpty());
        assertEquals(5, siege.history().researchPoints());
        var awards = Component.translatable("item.everdeep.master_talisman")
                .append(", ").append(Component.translatable("everdeep.permanent.points"))
                .append(", ").append(Component.translatable("everdeep.permanent.points"));
        assertRespawnsKeepResultWithoutAnnouncingAnotherPoint(siege, awards, 5L);
        assertEquals(5, reload().history().researchPoints());
    }

    @Test
    void allUnlocksPaySevenPointsForTwoBossesWithoutAnEmptyBallot() {
        var known = java.util.EnumSet.complementOf(java.util.EnumSet.of(POINTS));
        var siege = lose(20, Set.of(10, 20), known);
        assertEquals(List.of(POINTS, POINTS, POINTS), siege.permanent().granted());
        assertEquals(List.of(Choice.closed(siege.battleId(), 21)), one.ballots);
        assertEquals(one.ballots, two.ballots);
        assertEquals(one.chat.getLast(), two.chat.getLast());
        assertEquals(7, siege.history().researchPoints());
        var awards = Component.translatable("everdeep.permanent.points")
                .append(", ").append(Component.translatable("everdeep.permanent.points"))
                .append(", ").append(Component.translatable("everdeep.permanent.points"));
        assertRespawnsKeepResultWithoutAnnouncingAnotherPoint(siege, awards, 7L);
        assertEquals(7, SiegeData.load(checkpoints.getLast(), ZOMBIES).siege().history().researchPoints());
        reload().advancePermanent(60 * 20, team, n -> fail());
        assertEquals(7, data.siege().history().researchPoints());
    }

    private void assertRespawnsKeepResultWithoutAnnouncingAnotherPoint(Siege siege, Component awards, long balance) {
        var result = Component.translatable("everdeep.permanent.result", awards, balance);
        var guarantee = Component.translatable("everdeep.permanent.guaranteed");
        for (var player : List.of(one, two)) {
            assertEquals(result, player.chat.getLast());
            assertEquals(1, player.chat.stream().filter(guarantee::equals).count());
            player.arrive(false);
            for (int attempt = 0; attempt < 2; attempt++) {
                player.chat.clear();
                siege.respawn(player.current(), online());
                assertFalse(player.chat.contains(guarantee));
                assertEquals(result, player.chat.getLast());
                assertEquals(balance, siege.history().researchPoints());
            }
        }
    }

    @Test
    void firstModelEarlyDefeatCanYieldThreePointsExactlyOnceForTheWorld() {
        var siege = lose(0);
        var request = one.choice().vote(0);
        assertTrue(vote(one, request, n -> fail()));
        assertEquals(0, one.choice().selected());
        assertEquals(-1, two.choice().selected());
        assertFalse(vote(one, request, n -> fail()));
        assertTrue(vote(two, two.choice().vote(0), n -> fail()));
        assertEquals(3, siege.history().researchPoints());
        assertEquals(POINTS, siege.permanent().result());
        for (var player : List.of(one, two)) {
            assertTrue(player.chat.contains(Component.translatable("everdeep.permanent.guaranteed")));
        }
        assertEquals(one.chat.getLast(), two.chat.getLast());
        assertEquals(Component.translatable("everdeep.permanent.result",
                Component.translatable("everdeep.permanent.points"), 3L), two.chat.getLast());
        assertTrue(one.choice().options().isEmpty());
        assertTrue(two.choice().options().isEmpty());
        assertEquals(3, checkpoints.size());
        assertEquals(3, SiegeData.load(checkpoints.getLast(), ZOMBIES).siege().history().researchPoints());
        assertEquals(3, reload().history().researchPoints());
        assertFalse(vote(one, request, n -> fail()));
    }

    @Test
    void aFormerSpectatorWithAVoteMayJoinAsTheOnlyEligiblePlayer() {
        var siege = lose(0);
        assertTrue(vote(one, one.choice().vote(1), n -> fail()));
        one.arrive(true);
        siege.disconnected(one.current(), List.of(two.member));
        siege.disconnected(two.member, List.of());
        one.spectator = false;
        data.onJoin(one.current(), List.of(one.current()));
        assertEquals(CROSSBOW_TURRET, siege.permanent().result());
        assertTrue(one.choice().options().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void cancelledRestorationCannotChangeTheRosterDuringTheDefeatRecap(boolean respawn) {
        var siege = lose(0);
        var saved = new CompoundTag();
        data.waitingMode.apply(one.member.id(), saved, GameType.SURVIVAL, mode -> one.spectator = true);
        assertTrue(vote(one, one.choice().vote(1), n -> fail()));
        one.arrive(true);
        siege.disconnected(one.current(), List.of(two.member));
        siege.disconnected(two.member, List.of());
        var attempts = new ArrayList<GameType>();
        one.syncMode = () -> data.waitingMode.apply(one.member.id(), saved, GameType.SPECTATOR, mode -> {
            attempts.add(mode);
            if (attempts.size() == 1) return false;
            one.spectator = false;
            data.waitingMode.changed(one.current(), saved, List.of(one.current()));
            return true;
        });
        one.ballots.clear();
        one.syncMode.run();
        assertTrue(one.spectator);
        if (respawn) siege.respawn(one.current(), List.of(one.current()));
        else data.onJoin(one.current(), List.of(one.current()));
        assertTrue(one.ballots.stream().allMatch(c -> c.options().isEmpty()));
        assertTrue(siege.permanent().open());
        assertTrue(one.spectator);
        one.syncMode.run();
        assertFalse(one.spectator);
        data.onJoin(one.current(), List.of(one.current()));
        assertTrue(one.ballots.stream().allMatch(c -> c.options().isEmpty()));
        assertEquals(CROSSBOW_TURRET, siege.permanent().result());
        assertFalse(siege.votePermanent(siege.battleId(), 1, 1, one.member.id(), 0, 2, List.of(one.current()), n -> fail()));
    }

    @Test
    void changingTheRemainingVoterToSpectatorImmediatelyLocksTheResult() {
        var siege = lose(0);
        one.arrive(false);
        two.arrive(false);
        assertTrue(vote(one, one.choice().vote(1), n -> fail()));
        var change = one.choice().vote(0);
        two.watch(true);
        assertTrue(two.choice().options().isEmpty());
        assertFalse(siege.votePermanent(change.ballot(), change.wave(), change.round(), one.member.id(),
                change.option(), change.number(), online(), n -> fail()));
        assertEquals(CROSSBOW_TURRET, siege.permanent().result());
    }

    @Test
    void nineteenTicksAreEnoughToRegainTheButtonsAndCastAVote() {
        var siege = lose(0);
        one.arrive(false);
        two.arrive(false);
        siege.advancePermanent(siege.permanent().ticksLeft() - 19, team, n -> fail());
        two.watch(true);
        assertTrue(two.choice().options().isEmpty());
        two.watch(false);
        assertFalse(two.choice().options().isEmpty());
        assertEquals(1, two.choice().seconds());
        assertTrue(vote(two, two.choice().vote(1), n -> fail()));
        siege.advancePermanent(19, team, n -> fail());
        assertEquals(CROSSBOW_TURRET, siege.permanent().result());
    }

    @Test
    void cancelledRestorationOnArrivalRemovesUnavailableButtonsEvenOnPause() {
        var siege = lose(0);
        one.arrive(true);
        two.arrive(true);
        siege.advancePermanent(1200, online(), n -> fail());
        assertEquals(1200, siege.permanent().ticksLeft());
        assertTrue(one.choice().options().isEmpty());
        assertTrue(two.choice().options().isEmpty());
    }

    @Test
    void aSpectatorLosesTheButtonsEvenWhenNobodyElseIsOnline() {
        var siege = lose(0);
        assertTrue(siege.returnAfterDefeat(one.member.id(), null, core,
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        var display = new SiegeDisplay(c -> {}, one.chat::add, one.ballots::add, c -> {});
        var watching = new Participant(one.member.id(), OVERWORLD, true, true, notice ->
                display.deliver(data, notice, () -> new Participant(one.member.id(), OVERWORLD, true, true, n -> {}),
                        () -> fail(), () -> fail(), () -> fail()));
        data.waitingMode.changed(watching, new CompoundTag(), List.of(watching));
        assertEquals(Choice.closed(siege.battleId(), 1), one.choice());
        siege.advancePermanent(20, List.of(one.member), n -> fail());
        assertEquals(List.of("POINTS", "CROSSBOW_TURRET"), one.choice().options());
    }

    @Test
    void aSingleVoteAtTheDeadlineUnlocksTheTurretForTheTeam() {
        var siege = lose(0);
        long balance = siege.history().researchPoints();
        assertTrue(vote(one, one.choice().vote(1), n -> fail()));
        siege.advancePermanent(59 * 20, team, n -> fail());
        assertEquals(1, two.choice().seconds());
        assertTrue(siege.permanent().open());
        siege.advancePermanent(20, team, n -> fail());
        assertEquals(CROSSBOW_TURRET, siege.permanent().result());
        assertBothSeeResult("block.everdeep.crossbow_turret", balance);
        assertEquals(Set.of(CROSSBOW_TURRET), reload().permanent().unlocked());
        assertEquals(1, data.siege().history().researchPoints());
    }

    @Test
    void firstOpeningSurvivesANewDefeatAndTheNextTeamCanChooseTheDiscount() {
        var siege = lose(0);
        var target = new Siege.Target(core, new Cell(0, 67, 0));
        var site = new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) {
                assertFalse(data.siege().permanent().open());
                return true;
            }
        };
        assertEquals(Siege.Placement.REWARD_PENDING, siege.placeCore(target, OVERWORLD, true, target, site, team));
        var stale = one.choice().vote(1);
        assertTrue(vote(one, stale, n -> fail()));
        assertTrue(vote(two, two.choice().vote(1), n -> fail()));
        siege = reload();
        for (var player : team) {
            assertTrue(siege.returnAfterDefeat(player.id(), null, core,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        }
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, site, team));
        var solo = List.of(one.member);
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), solo));
        assertTrue(siege.defenderDied(one.member.id()));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(solo));
        assertEquals(2, siege.history().researchPoints());
        assertEquals(List.of("POINTS", "DISCOUNT"), one.choice().options());
        assertFalse(vote(one, stale, n -> fail()));
        var joining = new Player(3, NETHER);
        var both = List.of(one.member, joining.member);
        data.onJoin(joining.member, both);
        assertEquals(one.choice(), joining.choice());
        var request = joining.choice().vote(1);
        assertTrue(siege.votePermanent(request.ballot(), request.wave(), request.round(), joining.member.id(),
                request.option(), request.number(), both, n -> fail()));
        siege.disconnected(one.member, List.of(joining.member));
        assertEquals(Set.of(CROSSBOW_TURRET, DISCOUNT), reload().permanent().unlocked());
        assertEquals(2, data.siege().history().researchPoints());
    }

    @Test
    void aReplacedVoteCannotBeReplayedAndOfflineVotersDoNotTakePart() {
        var siege = lose(5);
        var ballot = one.choice().ballot();
        var id = one.member.id();
        assertFalse(siege.votePermanent(ballot, 6, 1, id, 0, 1, List.of(two.member), n -> fail()));
        assertFalse(siege.votePermanent(ballot, 6, 1, id, 3, 1, team, n -> fail()));
        assertFalse(siege.votePermanent(ballot, 6, 2, id, 1, 1, team, n -> fail()));
        assertFalse(siege.votePermanent(ballot, 5, 1, id, 1, 1, team, n -> fail()));
        var first = one.choice().vote(0);
        assertTrue(vote(one, first, n -> fail()));
        assertTrue(vote(one, one.choice().vote(2), n -> fail()));
        assertFalse(vote(one, first, n -> fail()));
        assertEquals(2, one.choice().selected());
        siege.disconnected(one.member, List.of(two.member));
        siege.advancePermanent(60 * 20, List.of(two.member), n -> {
            assertEquals(3, n);
            return 1;
        });
        assertEquals(CROSSBOW_TURRET, siege.permanent().result());
    }

    @Test
    void onlyLeadersTakePartInADraw() {
        var siege = lose(10);
        long balance = siege.history().researchPoints();
        assertTrue(vote(one, one.choice().vote(3), n -> fail()));
        assertTrue(vote(two, two.choice().vote(1), bound -> {
            assertEquals(2, bound);
            return 1;
        }));
        assertEquals(STONE_LAUNCHER, siege.permanent().result());
        assertBothSeeResult("block.everdeep.stone_launcher", balance);
        assertEquals(Set.of(STONE_LAUNCHER), siege.permanent().unlocked());
    }

    @Test
    void noVotesDrawsFromEveryDisplayedOptionOnce() {
        var siege = lose(5);
        long balance = siege.history().researchPoints();
        var options = one.choice().options();
        siege.advancePermanent(60 * 20, team, bound -> {
            assertEquals(options.size(), bound);
            return options.indexOf(DISCOUNT.name());
        });
        assertEquals(DISCOUNT, siege.permanent().result());
        assertBothSeeResult("everdeep.reward.discount.title", balance);
        siege.advancePermanent(60 * 20, team, n -> fail());
        assertEquals(Set.of(DISCOUNT), reload().permanent().unlocked());
    }

    private void assertBothSeeResult(String title, long balance) {
        for (var player : List.of(one, two)) {
            assertEquals(Choice.closed(data.siege().battleId(), player.choice().wave()), player.choice());
            assertEquals(Component.translatable("everdeep.permanent.result",
                    Component.translatable(title), balance), player.chat.getLast());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theLastLogoutPersistsTheExactRemainingTimeAfterASecondRoundVote(boolean spectatorStays) {
        var siege = lose(20, Set.of(10, 20), Set.of());
        one.arrive(false);
        two.arrive(false);
        choose(CROSSBOW_TURRET);
        assertTrue(vote(one, one.choice().vote(0), n -> fail()));
        siege.advancePermanent(317, team, n -> fail());
        var paused = siege.permanent();
        Runnable save = () -> checkpoints.add(data.save(new CompoundTag(), null));
        var watcher = new Player(3, END);
        watcher.spectator = true;
        List<Participant> remaining = spectatorStays ? List.of(watcher.current()) : List.of();
        data.onLogout(one.member, spectatorStays ? List.of(two.member, watcher.current()) : List.of(two.member), save);
        data.onLogout(two.member, remaining, save);
        siege.advancePermanent(paused.ticksLeft(), remaining, n -> fail());
        assertEquals(paused, siege.permanent());
        data = SiegeData.load(checkpoints.getLast(), ZOMBIES);
        assertEquals(paused, data.siege().permanent());
    }

    @Test
    void scenario18ResumeTheSecondChoiceReplayTheDefeatAndBuildOnlyAfterTheLastResult() {
        var siege = lose(20, Set.of(10, 20), Set.of());
        long oldBattle = siege.battleId() - 1;
        one.arrive(false);
        two.arrive(false);
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        long generation = siege.expeditions().generation();
        var losses = siege.inventoryLosses();
        choose(CROSSBOW_TURRET);
        var vote = one.choice().vote(0);
        assertTrue(vote(one, vote, n -> fail()));
        siege.advancePermanent(419, team, n -> fail());
        var saved = siege.permanent();
        Runnable save = () -> checkpoints.add(data.save(new CompoundTag(), null));
        data.onLogout(one.member, List.of(two.member), save);
        data.onLogout(two.member, List.of(), save);
        data = SiegeData.load(checkpoints.getLast(), ZOMBIES);
        siege = data.siege();
        siege.advancePermanent(saved.ticksLeft() + 1, List.of(), n -> fail());
        assertEquals(Siege.Outcome.UNDECIDED, data.finishBattle(oldBattle, List.of(), p -> fail(), (p, a) -> fail()));
        assertEquals(saved, siege.permanent());
        assertEquals(1, siege.history().defeats());
        assertEquals(1, siege.history().researchPoints());
        assertEquals(generation, siege.expeditions().generation());
        assertFalse(siege.expeditions().changing());
        assertEquals(losses, siege.inventoryLosses());
        assertTrue(siege.pendingReturns().isEmpty());

        one.chat.clear();
        two.chat.clear();
        one.ballots.clear();
        two.ballots.clear();
        data.onJoin(two.member, List.of(two.member));
        data.onJoin(one.member, team);
        for (var player : List.of(one, two)) {
            assertEquals(1, player.ballots.size());
            assertEquals(2, player.choice().round());
            assertEquals(3, player.choice().total());
            assertEquals(saved.options().stream().map(Enum::name).toList(), player.choice().options());
            assertEquals(Math.ceilDiv(saved.ticksLeft(), 20), player.choice().seconds());
            assertEquals(Component.translatable("everdeep.permanent.result",
                    Component.translatable("block.everdeep.crossbow_turret"), 1L), player.chat.getLast());
        }
        assertEquals(vote, one.choice().lastVote());
        assertEquals(-1, two.choice().selected());
        assertFalse(vote(one, vote, n -> fail()));

        var target = new Siege.Target(core, new Cell(0, 67, 0));
        var site = new Site();
        assertEquals(Siege.Placement.REWARD_PENDING, siege.placeCore(target, OVERWORLD, true, target, site, team));
        assertEquals(1, site.items);
        assertTrue(vote(two, two.choice().vote(0), n -> fail()));
        assertEquals(3, two.choice().round());
        assertEquals(Siege.Placement.REWARD_PENDING, siege.placeCore(target, OVERWORLD, false, null, site, team));
        assertEquals(1, site.items);
        assertTrue(vote(one, one.choice().vote(0), n -> fail()));
        var last = two.choice().vote(1);
        assertTrue(vote(two, last, bound -> {
            assertEquals(2, bound);
            return 1;
        }));
        assertEquals(one.chat.getLast(), two.chat.getLast());
        assertTrue(one.choice().options().isEmpty());
        assertEquals(one.choice(), two.choice());
        assertFalse(vote(two, last, n -> fail()));

        data = SiegeData.load(checkpoints.getLast(), ZOMBIES);
        siege = data.siege();
        var granted = List.of(CROSSBOW_TURRET, POINTS, DISCOUNT);
        assertEquals(granted, siege.permanent().granted());
        assertEquals(3, siege.history().researchPoints());
        siege.advancePermanent(1200, team, n -> fail());
        assertEquals(Siege.Placement.PREVIEW, siege.placeCore(target, OVERWORLD, false, null, site, team));
        assertEquals(1, site.items);
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, site, team));
        assertEquals(0, site.items);
        siege = reload();
        assertEquals(Siege.Outcome.UNDECIDED, data.finishBattle(oldBattle, team, p -> fail(), (p, a) -> fail()));
        assertTrue(siege.lastDefeat().isEmpty());
        assertEquals(1, siege.view().orElseThrow().wave().number());
        assertEquals(BaseAssets.EMPTY, siege.view().orElseThrow().assets());
        assertEquals(granted, siege.permanent().granted());
        assertEquals(Set.of(CROSSBOW_TURRET, DISCOUNT), siege.permanent().unlocked());
        assertEquals(3, siege.history().researchPoints());
    }

    private static final class Site implements Siege.Site {
        int items = 1;

        public boolean freeAndSupported(Cell part) { return true; }
        public boolean install(List<Cell> parts) {
            assertEquals(9, parts.size());
            assertEquals(1, items);
            items--;
            return true;
        }
    }

    @Test
    void theTeamCanRebuildAllThreeWeaponsButDoesNotGetThemBackOnDefeat() {
        var turret = "everdeep:crossbow_turret";
        var launcher = "everdeep:stone_launcher";
        var pusher = "everdeep:piston_pusher";
        var ids = List.of(turret, launcher, pusher);
        var book = ids.stream().map(ResourceLocation::parse).toList();
        var siege = lose(20, Set.of(10, 20), Set.of());
        assertTrue(ids.stream().noneMatch(siege::canCraft));
        assertTrue(one.recipes.isEmpty());
        choose(CROSSBOW_TURRET);
        assertEquals(Set.of(book.getFirst()), one.recipes);
        assertEquals(one.recipes, two.recipes);
        assertTrue(siege.canCraft(turret));
        assertFalse(siege.canCraft(launcher));
        assertFalse(siege.canCraft(pusher));
        choose(STONE_LAUNCHER);
        assertEquals(Set.copyOf(book.subList(0, 2)), two.recipes);
        assertTrue(siege.canCraft(launcher));
        assertFalse(siege.canCraft(pusher));
        choose(PISTON_PUSHER);
        assertEquals(Set.copyOf(book), one.recipes);
        assertEquals(one.recipes, two.recipes);
        assertTrue(ids.stream().allMatch(siege::canCraft));
        one.arrive(false);
        two.arrive(false);
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        var target = new Siege.Target(core, new Cell(0, 67, 0));
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, new Site(), team));
        int x = 3;
        for (var kind : Weapon.Kind.values()) {
            assertTrue(siege.installWeapon(one.member, new Cell(x++, 68, 0), kind,
                    GearRarity.COMMON, 0, () -> true));
        }
        assertEquals(3, siege.installedWeapons().size());
        var solo = List.of(one.member);
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), solo));
        assertTrue(siege.defenderDied(one.member.id()));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(solo));
        assertTrue(siege.installedWeapons().isEmpty());
        assertTrue(siege.votePermanent(siege.battleId(), 1, 1, one.member.id(), 0, 1, solo, n -> fail()));
        one.arrive(false);
        siege = reload();
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, new Site(), team));
        var newcomer = new Player(3, OVERWORLD);
        data.onJoin(newcomer.member, List.of(one.member, two.member, newcomer.member));
        newcomer.refreshRecipes();
        assertEquals(Set.copyOf(book), newcomer.recipes);
        assertTrue(siege.installedWeapons().isEmpty());
        assertEquals(BaseAssets.EMPTY, siege.view().orElseThrow().assets());
        assertTrue(ids.stream().allMatch(siege::canCraft));
        var separate = new Siege(ZOMBIES);
        assertTrue(ids.stream().noneMatch(separate::canCraft));
        var unrelated = ResourceLocation.parse("minecraft:stick");
        newcomer.recipes.add(unrelated);
        RecipeAccess.sync(separate, newcomer.recipes::contains, r -> fail(), newcomer.recipes::removeAll);
        assertEquals(Set.of(unrelated), newcomer.recipes);
    }

    @Test
    void aRecipeSettledByTheFirstReturningPlayerIsInTheBookOnLogin() {
        var siege = lose(0);
        assertTrue(vote(one, one.choice().vote(1), n -> fail()));
        siege.disconnected(one.member, List.of(two.member));
        siege.disconnected(two.member, List.of());
        reload();
        data.onJoin(one.member, List.of(one.member));
        one.refreshRecipes();
        assertEquals(Set.of(ResourceLocation.parse("everdeep:crossbow_turret")), one.recipes);
        data.onJoin(two.member, team);
        two.refreshRecipes();
        assertEquals(one.recipes, two.recipes);
        RecipeAccess.sync(data.siege(), two.recipes::contains, r -> fail(), r -> fail());
    }

    @Test
    void firstModelExpeditionGearAndEveryArtifactUnlockForTheEntireWorld() {
        var starter = List.of("everdeep:miners_bag", "everdeep:backpack", "everdeep:hand_drill", "everdeep:lava_cooler");
        var rewards = List.of(AUTO_DRILL, FEATHER, ARCHER_WARD, FIRE_WARD, WIND_RING,
                MINER_RING, PROSPECTOR_RING, MASTER_TALISMAN);
        var fresh = new Siege(ZOMBIES);
        assertTrue(starter.stream().allMatch(fresh::canCraft));
        for (var reward : rewards) assertFalse(fresh.canCraft(recipeId(reward).toString()));

        var siege = lose(90, Set.of(10, 20, 30, 40, 50, 60, 70, 80, 90), Set.of());
        assertFalse(one.choice().options().contains(AUTO_DRILL.name()));
        assertFalse(one.choice().options().contains(FEATHER.name()));
        choose(CROSSBOW_TURRET);
        choose(DISCOUNT);
        var known = new HashSet<>(Set.of(recipeId(CROSSBOW_TURRET)));
        assertEquals(known, one.recipes);
        for (var reward : rewards) {
            var id = recipeId(reward);
            assertFalse(siege.canCraft(id.toString()));
            choose(reward);
            known.add(id);
            assertTrue(siege.canCraft(id.toString()));
            assertEquals(known, one.recipes);
            assertEquals(known, two.recipes);
            for (var offered : siege.permanent().options()) assertFalse(known.contains(recipeId(offered)));
        }
        assertFalse(siege.permanent().open());
        var restored = reload();
        var newcomer = new Player(3, OVERWORLD);
        data.onJoin(newcomer.member, List.of(newcomer.member));
        newcomer.refreshRecipes();
        assertEquals(known, newcomer.recipes);
        assertTrue(known.stream().allMatch(key -> restored.canCraft(key.toString())));
        assertTrue(starter.stream().allMatch(restored::canCraft));
        assertFalse(restored.canCraft("everdeep:stone_launcher"));
        assertFalse(restored.canCraft("everdeep:piston_pusher"));
    }

    private static ResourceLocation recipeId(Reward reward) {
        return ResourceLocation.fromNamespaceAndPath("everdeep", reward.name().toLowerCase(java.util.Locale.ROOT));
    }

    @Test
    void anotherWeaponAllowsArtifactsButOnlyTheTurretAllowsTheAutoDrill() {
        var siege = lose(20, Set.of(10, 20), Set.of());
        choose(STONE_LAUNCHER);
        choose(DISCOUNT);
        assertTrue(siege.permanent().options().contains(FEATHER));
        assertFalse(siege.permanent().options().contains(AUTO_DRILL));
        choose(FEATHER);
        assertTrue(siege.canCraft("everdeep:feather"));
        assertFalse(siege.canCraft("everdeep:auto_drill"));
    }
}
