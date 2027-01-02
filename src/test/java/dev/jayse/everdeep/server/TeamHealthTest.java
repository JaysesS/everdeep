package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards.Bonus;
import dev.jayse.everdeep.siege.WaveRewards.Health;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.Research.Technology.*;
import static dev.jayse.everdeep.siege.TestWaves.study;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.WaveRewards.Bonus.*;
import static dev.jayse.everdeep.siege.TestWaves.finishRewards;
import static org.junit.jupiter.api.Assertions.*;

class TeamHealthTest {
    private final Cell core = new Cell(3, 73, 7);
    private final Wave wave = Wave.announce(1, 2, core, ZOMBIES);
    private SiegeData data = new SiegeData(new Siege(ZOMBIES, Siege.View.preparation(core, 862.5, wave)));

    private final class Player {
        final UUID id;
        final Siege.Dimension world;
        final List<Component> chat = new ArrayList<>();
        final List<Component> bars = new ArrayList<>();
        final SiegeDisplay display = new SiegeDisplay(bars::add, chat::add, choice -> {}, alert -> {});
        CompoundTag saved = new CompoundTag();
        Health health;
        int losses;
        int lossesBeforeSync;
        boolean spectator;
        boolean restoreOnPreparation;

        Player(int number, Siege.Dimension world, double health) {
            this.id = new UUID(7, number);
            this.world = world;
            this.health = new Health(health, 0);
        }

        void login() {
            login(() -> fail());
        }

        void login(Runnable respawn) {
            saved = saved.copy();
            MiningWorlds.redirect(new CompoundTag(), data, id, saved, () -> losses++);
            lossesBeforeSync = losses;
            if (health.extra() > 0 && data.clearPreviousHearts(saved, health.extra())) {
                health = new Health(Math.min(health.health(), 20), 0);
            }
            data.restoreCondition(id, saved, () -> (float) health.health(), hp -> fail(), respawn, () -> losses++);
            if (data.siege().view().filter(v -> v.revivals().containsKey(id)).isEmpty()) {
                ObserverItems.deliver(data, saved, item -> item);
            }
            data.onJoin(member());
        }

        Participant member() {
            return new Participant(id, world, true, spectator, notice ->
                    display.deliver(data, notice, this::member, () -> {
                        if (restoreOnPreparation && notice.view().stage() == Siege.Stage.PREPARATION) {
                            spectator = false;
                            data.siege().admit(member());
                        }
                    }, () -> {
                        health = SiegeData.applyHearts(data.siege(), id, saved, health.health(),
                                health.extra(), health.extra(), true).orElse(health);
                    }, () -> data.restoreCondition(id, saved, () -> (float) health.health(), hp -> fail(),
                            () -> health = new Health(20, 0), () -> losses++)));
        }
    }

    private final Player one = new Player(1, OVERWORLD, 13.5);
    private final Player two = new Player(2, NETHER, 6);
    private final Player guest = new Player(3, END, 18);

    private List<Participant> team() {
        return List.of(one.member(), two.member());
    }

    private void start() {
        var siege = data.siege();
        if (siege.expeditions().changing()) {
            assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        }
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team()));
    }

    private List<UUID> deploy() {
        var siege = data.siege();
        var enemies = new ArrayList<UUID>();
        assertTrue(siege.deploy(group -> {
            enemies.add(new UUID(siege.battleId(), enemies.size() + 1));
            return enemies.getLast();
        }));
        return enemies;
    }

    private void earn(Bonus bonus, List<Participant> present) {
        var siege = data.siege();
        for (var enemy : deploy()) assertTrue(siege.enemyDied(enemy, present));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(present));
        int number = siege.view().orElseThrow().wave().number();
        assertTrue(siege.vote(number, one.id, bonus, present, n -> fail()));
        assertTrue(siege.vote(number, two.id, bonus, present, n -> fail()));
        assertEquals(Siege.Stage.PREPARATION, siege.view().orElseThrow().stage());
    }

    private void restart() {
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        assertTrue(data.siege().pauseIfNeeded(List.of()));
        team().forEach(data::onJoin);
        assertTrue(data.siege().resume(one.id, data.siege().battleId(), team()));
    }

    @Test
    void firstModelBothPlayersSeeTwoIncreasesFromTheSameBaseWithoutHealingTheCore() {
        assertEquals(1000, data.siege().view().orElseThrow().maxHealth());
        for (double maximum : new double[]{1100, 1200}) {
            start();
            earn(CORE, team());
            var view = data.siege().view().orElseThrow();
            assertEquals(maximum, view.maxHealth());
            assertEquals(137.5, view.maxHealth() - view.health());
            for (var player : List.of(one, two)) {
                assertTrue(player.chat.contains(Component.translatable("everdeep.core.status",
                        core.x(), core.y(), core.z(), view.health(), maximum)));
                assertTrue(player.bars.getLast().getSiblings()
                        .contains(Component.literal(" · ♥ " + view.health() + "/" + maximum)));
            }
            restart();
            assertEquals(view, data.siege().view().orElseThrow());
            for (var player : List.of(one, two)) {
                var phase = SiegeMessages.phase(view, player.id);
                assertTrue(player.chat.contains(Component.translatable("everdeep.pause.status",
                        phase, view.health(), maximum, view.assets().coins())));
            }
        }
    }

    @Test
    void firstModelWoundedPlayersKeepTheirDeficitsAndLoseBothKindsOfBonusAfterDefeat() {
        for (int extra : new int[]{2, 4}) {
            start();
            earn(HEART, team());
            assertEquals(new Health(13.5 + extra, extra), one.health);
            assertEquals(new Health(6 + extra, extra), two.health);
            restart();
            assertEquals(new Health(13.5 + extra, extra), one.health);
            assertEquals(new Health(6 + extra, extra), two.health);
        }
        for (int maximum : new int[]{1100, 1200}) {
            start();
            earn(CORE, team());
            assertEquals(maximum, data.siege().view().orElseThrow().maxHealth());
        }
        start();
        var siege = data.siege();
        assertTrue(siege.defenderDied(one.member()));
        assertTrue(siege.defenderDied(two.member()));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team()));
        assertEquals(0, one.health.extra());
        assertEquals(0, two.health.extra());
        assertTrue(siege.lastDefeat().orElseThrow().rewards().earned().isEmpty());
        placeNextCore();
        assertEquals(1000, siege.view().orElseThrow().maxHealth());
        assertEquals(1000, siege.view().orElseThrow().health());
        assertEquals(0, one.health.extra());
        assertEquals(0, two.health.extra());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void firstModelStrongShellAndOneWaveRewardAddInEitherOrder(boolean studyFirst) {
        data = new SiegeData(new Siege(ZOMBIES, Siege.View.preparation(core, 862.5, wave), 2,
                new Siege.History(1, 0, 0, 0, Set.of(), 2), Set.of()));
        var wall = new Cell(4, 73, 8);
        var stone = Breach.Block.of("minecraft:stone", 1.5F);
        for (int step = 1; step <= 2; step++) {
            if (studyFirst == (step == 1)) study(data.siege(), team(), STRONG_SHELL);
            else {
                start();
                earn(CORE, team());
            }
            double maximum = 1000 + step * 100;
            var view = data.siege().view().orElseThrow();
            assertEquals(maximum, view.maxHealth());
            assertEquals(maximum - 137.5, view.health());
            for (var player : List.of(one, two)) {
                assertTrue(player.bars.getLast().getSiblings()
                        .contains(Component.literal(" · ♥ " + view.health() + "/" + maximum)));
            }
            assertEquals(stone, data.siege().wallBlock(wall, stone, true));
            restart();
            assertEquals(view, data.siege().view().orElseThrow());
        }
        study(data.siege(), team(), FORTIFICATION);
        start();
        var siege = data.siege();
        assertEquals(33, siege.wallBlock(wall, stone, true).strength());
        assertEquals(1200, siege.view().orElseThrow().maxHealth());
        for (var member : team()) assertTrue(siege.defenderDied(member));
        assertEquals(0, siege.view().orElseThrow().health());
        assertEquals(1100, siege.view().orElseThrow().maxHealth());
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team()));
        placeNextCore();
        restart();
        var next = data.siege().view().orElseThrow();
        assertEquals(1100, next.maxHealth());
        assertEquals(1100, next.health());
        assertEquals(33, data.siege().wallBlock(wall, stone, true).strength());
        assertTrue(next.rewards().earned().isEmpty());
    }

    private void placeNextCore() {
        var siege = data.siege();
        for (var player : team()) {
            assertTrue(siege.returnAfterDefeat(player.id(), null, core,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        }
        placeCore();
    }

    @ParameterizedTest
    @CsvSource({"28,false", "29,false", "28,true", "29,true"})
    void anOldShellInBattleAddsItsBonusOnceAndCannotReviveADefeatedCore(int format, boolean defeated) {
        data = new SiegeData(new Siege(ZOMBIES, Siege.View.preparation(core, 862.5, wave), 2,
                new Siege.History(1, 0, 0, 0, Set.of(), 1), Set.of()));
        study(data.siege(), team(), STRONG_SHELL);
        start();
        earn(CORE, team());
        start();
        if (defeated) for (var member : team()) assertTrue(data.siege().defenderDied(member));
        var saved = data.save(new CompoundTag(), null);
        saved.putInt("format", format);
        saved.putDouble("health", defeated ? 0 : 962.5);
        for (int load = 0; load < 2; load++) {
            data = SiegeData.load(saved, ZOMBIES);
            var view = data.siege().view().orElseThrow();
            assertEquals(defeated, view.defeatPending());
            assertEquals(defeated ? 1100 : 1200, view.maxHealth());
            assertEquals(defeated ? 0 : 1062.5, view.health());
            saved = data.save(new CompoundTag(), null);
        }
    }

    @Test
    void knowledgeLearnedBetweenSiegesAppliesOnPlacementAfterRestart() {
        data = new SiegeData(new Siege(ZOMBIES, null, 2, new Siege.History(1, 0, 0, 0, Set.of(), 2), Set.of()));
        study(data.siege(), team(), STRONG_SHELL);
        study(data.siege(), team(), FORTIFICATION);
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        placeCore();
        var view = data.siege().view().orElseThrow();
        assertEquals(1100, view.health());
        assertEquals(1100, view.maxHealth());
        assertEquals(33, data.siege().wallBlock(new Cell(4, 73, 8), new Breach.Block("stone", 30), true).strength());
        for (var player : List.of(one, two)) assertTrue(player.chat.contains(Component.translatable(
                "everdeep.core.status", core.x(), core.y(), core.z(), 1100.0, 1100.0)));
    }

    private void placeCore() {
        var siege = data.siege();
        var site = new Siege.Site() {
            @Override public boolean freeAndSupported(Cell part) { return true; }
            @Override public boolean install(List<Cell> parts) { return true; }
        };
        var target = new Siege.Target(core, new Cell(3, 72, 7));
        finishRewards(siege, team());
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, site, team()));
    }

    private void assertGuestHasAllHearts() {
        int extra = data.siege().view().orElseThrow().rewards().extraHealth();
        assertTrue(extra > 0);
        assertEquals(new Health(18 + extra, extra), guest.health);
    }

    @Test
    void theFirstAdmissionAfterSpectatingGrantsAllHeartsExactlyOnce() {
        start();
        earn(HEART, team());
        start();
        guest.spectator = true;
        data.onJoin(guest.member());
        assertEquals(new Health(18, 0), guest.health);
        earn(HEART, List.of(one.member(), two.member(), guest.member()));
        assertFalse(data.siege().siegeMembers().contains(guest.id));
        assertEquals(new Health(18, 0), guest.health);
        guest.spectator = false;
        data.preparationAccessChanged(guest.member());
        assertTrue(data.siege().siegeMembers().contains(guest.id));
        assertGuestHasAllHearts();
        data.preparationAccessChanged(guest.member());
        data.onJoin(guest.member());
        assertGuestHasAllHearts();
    }

    @Test
    void anEarlierParticipantReceivesMissedHeartsWhenRejoiningDuringAnotherBattle() {
        data.onJoin(guest.member());
        assertTrue(data.siege().siegeMembers().contains(guest.id));
        assertFalse(data.siege().disconnected(guest.member(), team()));
        start();
        earn(HEART, team());
        restart();
        start();
        data.onJoin(guest.member());
        assertEquals(Siege.Admission.WAITING, data.siege().view().orElseThrow().admission(guest.id));
        assertGuestHasAllHearts();
        data.onJoin(guest.member());
        assertGuestHasAllHearts();
    }

    @Test
    void theFirstAdmissionCanOccurDuringTheResultAnnouncement() {
        start();
        guest.spectator = true;
        guest.restoreOnPreparation = true;
        data.onJoin(guest.member());
        assertFalse(data.siege().siegeMembers().contains(guest.id));
        earn(HEART, List.of(one.member(), two.member(), guest.member()));
        assertEquals(2, data.siege().view().orElseThrow().wave().participants());
        assertTrue(data.siege().siegeMembers().contains(guest.id));
        assertGuestHasAllHearts();
        assertEquals(1, guest.chat.stream().filter(SiegeMessages.result(data.siege().view().orElseThrow())::equals).count());
    }

    @Test
    void theFirstAdmissionWaitsForTheOutstandingTransferFromAnEarlierDefeat() {
        start();
        earn(HEART, team());
        var previous = data.siege();
        var siege = new Siege(ZOMBIES, previous.view().orElseThrow(), previous.battleId(),
                new Siege.History(1, 1), Set.of(guest.id));
        data = new SiegeData(siege);
        data.onJoin(guest.member());
        data.onJoin(guest.member());
        assertFalse(siege.siegeMembers().contains(guest.id));
        assertEquals(new Health(18, 0), guest.health);
        assertTrue(siege.returnAfterDefeat(guest.id, null, core,
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        data.afterReturn(guest.member(), List.of(one.member(), two.member(), guest.member()));
        assertTrue(siege.siegeMembers().contains(guest.id));
        assertGuestHasAllHearts();
        data.onJoin(guest.member());
        assertGuestHasAllHearts();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void returningOnPauseRestoresAllMissedHeartsBeforeManualResume(boolean battle) {
        data.onJoin(guest.member());
        data.siege().disconnected(guest.member(), team());
        for (int i = 0; i < 2; i++) {
            start();
            earn(HEART, team());
        }
        if (battle) start();
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        data.onJoin(guest.member());
        assertTrue(siege.paused());
        assertEquals(!battle, siege.canResume(guest.member()));
        assertGuestHasAllHearts();
        data.onJoin(one.member());
        assertTrue(siege.resume(one.id, siege.battleId(), List.of(guest.member(), one.member())));
        assertGuestHasAllHearts();
    }

    @Test
    void missedHeartsCannotHealASurvivorAfterTheLastDefenderFalls() {
        guest.health = new Health(10, 0);
        data.onJoin(guest.member());
        var siege = data.siege();
        siege.disconnected(guest.member(), team());
        start();
        earn(HEART, team());
        start();
        assertTrue(siege.defenderDied(one.member()));
        assertTrue(siege.defenderDied(two.member()));
        assertTrue(siege.view().orElseThrow().defeatPending());
        var online = List.of(one.member(), two.member(), guest.member());
        data.onJoin(guest.member(), online);
        var onJoin = guest.health;
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(online));
        assertAll(() -> assertEquals(new Health(10, 0), onJoin),
                () -> assertEquals(new Health(10, 0), guest.health));
    }

    @Test
    void oldBonusForASpectatorWithoutAdmissionIsRemovedOnLogin() {
        start();
        earn(HEART, team());
        guest.spectator = true;
        guest.health = new Health(18, data.siege().view().orElseThrow().rewards().extraHealth());
        assertTrue(guest.health.extra() > 0);
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        guest.login();
        assertFalse(data.siege().siegeMembers().contains(guest.id));
        assertEquals(new Health(18, 0), guest.health);
        loseWithoutGuest();
        assertEquals(Siege.Outcome.DEFEAT, data.siege().finishBattle(team()));
        guest.login();
        assertEquals(0, guest.losses);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void savingAdmissionAndHeartsInEitherOrderDoesNotHealTwice(boolean playerFirst) {
        start();
        earn(HEART, team());
        var beforeAdmission = data.save(new CompoundTag(), null);
        data.onJoin(guest.member());
        assertGuestHasAllHearts();
        var afterAdmission = data.save(new CompoundTag(), null);
        if (!playerFirst) {
            guest.health = new Health(18, 0);
            guest.saved = new CompoundTag();
        }
        data = SiegeData.load(playerFirst ? beforeAdmission : afterAdmission, ZOMBIES);
        var siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        guest.login();
        var onPause = guest.health;
        assertTrue(siege.resume(guest.id, siege.battleId(), List.of(guest.member())));
        assertGuestHasAllHearts();
        assertEquals(guest.health, onPause);
        assertTrue(siege.siegeMembers().contains(guest.id));
    }

    @Test
    void losingTheCoreEndsBothBonusesBeforeTheChunksAreReady() {
        var baseMax = data.siege().view().orElseThrow().maxHealth();
        for (var bonus : List.of(HEART, HEART, CORE, CORE)) {
            start();
            earn(bonus, team());
        }
        start();
        var siege = data.siege();
        assertTrue(siege.view().orElseThrow().maxHealth() > baseMax);
        var strike = new CoreAttack(deploy().getFirst(), core.x(), core.y(), core.z(), cell -> true);
        for (long tick = 0; !siege.view().orElseThrow().defeatPending(); tick += CoreAttack.INTERVAL) {
            assertFalse(siege.strikeCore(tick, List.of(strike), team()).isEmpty());
        }
        siege.disconnected(two.member(), List.of(one.member()));
        data.onJoin(two.member(), team());
        for (var player : List.of(one, two)) {
            assertEquals(0, player.health.extra());
            assertTrue(player.bars.getLast().getSiblings().contains(Component.literal(" · ♥ 0.0/" + baseMax)));
        }
        assertEquals(baseMax, siege.view().orElseThrow().maxHealth());
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team()));
    }

    @Test
    void aLegacyBonusWithNoProofOfAdmissionDoesNotHealAgainOnResume() {
        start();
        earn(HEART, team());
        guest.health = new Health(18, data.siege().view().orElseThrow().rewards().extraHealth());
        var before = guest.health;
        var siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        guest.login();
        assertFalse(siege.siegeMembers().contains(guest.id));
        assertEquals(0, guest.health.extra());
        assertTrue(siege.resume(guest.id, siege.battleId(), List.of(guest.member())));
        assertEquals(before, guest.health);
    }

    @Test
    void losingAllDefendersEndsHeartsEvenWhenTheBaseHasNotLoadedYet() {
        start();
        earn(HEART, team());
        start();
        var siege = data.siege();
        assertTrue(siege.defenderDied(one.member()));
        assertTrue(siege.defenderDied(two.member()));
        assertTrue(siege.view().orElseThrow().defeatPending());
        for (int attempt = 0; attempt < 2; attempt++) {
            assertEquals(Siege.Outcome.UNDECIDED, data.finishBattle(siege.battleId(), team(),
                    part -> fail(), (center, assets) -> fail(), false));
            assertEquals(0, one.health.extra());
            assertEquals(0, two.health.extra());
        }
        assertEquals(Siege.Outcome.DEFEAT, data.finishBattle(siege.battleId(), team(),
                part -> {}, (center, assets) -> {}, true));
    }

    @Test
    void theSameHeartCannotHealASurvivorWhenTheWorldPredatesTheDefeat() {
        start();
        earn(HEART, team());
        data.onJoin(guest.member());
        var paid = guest.health;
        start();
        var beforeLoss = data.save(new CompoundTag(), null);
        var siege = data.siege();
        siege.defenderDied(one.member());
        siege.defenderDied(two.member());
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of(one.member(), two.member(), guest.member())));
        assertEquals(0, guest.health.extra());
        data = SiegeData.load(beforeLoss, ZOMBIES);
        guest.login();
        assertEquals(paid, guest.health);
    }

    @ParameterizedTest
    @CsvSource({"false,false,false", "false,true,false", "true,false,false", "true,true,false", "true,false,true"})
    void theHeartGrantProvesParticipationBeforeInventorySyncEvenAfterTheLoss(
            boolean finished, boolean alreadyLost, boolean legacy) {
        start();
        earn(HEART, team());
        var beforeAdmission = data.save(new CompoundTag(), null);
        guest.login();
        assertGuestHasAllHearts();
        if (legacy) {
            // The first player receipt recorded admission, but no inventory counter.
            var old = new CompoundTag();
            old.putInt("everdeep_hearts_siege", data.siege().history().defeats());
            old.putInt("everdeep_hearts_admission", data.siege().history().defeats());
            guest.saved.put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, old);
        }
        if (alreadyLost) {
            loseWithoutGuest();
            assertEquals(Siege.Outcome.DEFEAT, data.siege().finishBattle(team()));
            guest.login();
            assertEquals(1, guest.losses);
        }

        data = SiegeData.load(beforeAdmission, ZOMBIES);
        var siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        team().forEach(data::onJoin);
        assertTrue(siege.resume(one.id, siege.battleId(), team()));
        loseWithoutGuest();
        if (finished) assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team()));
        guest.login();
        assertEquals(1, guest.lossesBeforeSync);
        assertEquals(1, guest.losses);
        assertEquals(0, guest.health.extra());
        if (!finished) assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team()));
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        guest.login();
        assertEquals(1, guest.losses);
    }

    private void loseWithoutGuest() {
        start();
        assertTrue(data.siege().defenderDied(one.member()));
        assertTrue(data.siege().defenderDied(two.member()));
    }

    @Test
    void theFirstHeartAfterARealLossCanBeEarnedAndLostAgain() {
        guest.health = new Health(6, 0);
        for (int defeat = 1; defeat <= 2; defeat++) {
            start();
            earn(HEART, team());
            double previous = guest.health.health();
            guest.login();
            assertTrue(guest.health.extra() > 0);
            assertEquals(previous + guest.health.extra(), guest.health.health());
            loseWithoutGuest();
            assertEquals(Siege.Outcome.DEFEAT, data.siege().finishBattle(team()));
            guest.login();
            assertEquals(defeat, guest.lossesBeforeSync);
            guest.login();
            assertEquals(defeat, guest.losses);
            assertEquals(0, guest.health.extra());
            if (defeat == 1) placeNextCore();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void replayingOneOrBothHeartsAfterAnOfflineLossCannotHealAgain(boolean partial) {
        guest.health = new Health(10, 0);
        guest.login();
        start();
        earn(HEART, team());
        guest.login();
        var earlier = data.save(new CompoundTag(), null);
        start();
        earn(HEART, team());
        guest.login();
        var both = guest.health;
        var later = data.save(new CompoundTag(), null);
        assertTrue(both.extra() > 0);
        loseWithoutGuest();
        assertEquals(Siege.Outcome.DEFEAT, data.siege().finishBattle(team()));
        guest.login();
        assertEquals(new Health(both.health(), 0), guest.health);
        data = SiegeData.load(partial ? earlier : later, ZOMBIES);
        guest.login();
        assertEquals(both.health(), guest.health.health());
        if (partial) {
            assertTrue(guest.health.extra() < both.extra());
            start();
            earn(HEART, team());
            guest.login();
        }
        assertEquals(both, guest.health);
    }

    private CompoundTag grantAfterPlacement() {
        data = new SiegeData(ZOMBIES);
        var beforeCore = data.save(new CompoundTag(), null);
        placeCore();
        start();
        earn(HEART, team());
        guest.login();
        return beforeCore;
    }

    private CompoundTag restoreBeforePlacement(boolean fallen, boolean worldFirst) {
        var beforeCore = grantAfterPlacement();
        assertGuestHasAllHearts();
        var diamond = MiningRecoveryTest.inventory("diamond", 1).getCompound(0);
        if (fallen) {
            var siege = data.siege();
            assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
            var defenders = List.of(one.member(), two.member(), guest.member());
            assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), defenders));
            assertTrue(siege.defenderDied(guest.member()));
            data.recordObserver(guest.id, guest.saved);
            guest.health = new Health(Siege.OBSERVER_HEALTH, guest.health.extra());
            ObserverItems.hold(guest.saved.getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG), diamond);
        }
        var original = guest.saved.copy();
        var originalHealth = guest.health;
        data = SiegeData.load(beforeCore, ZOMBIES);
        if (fallen) {
            guest.login(() -> guest.health = new Health(20, 0));
            finishGuestTransfer();
        } else guest.login();
        assertEquals(0, guest.losses);
        assertEquals(0, guest.health.extra());
        data.onLogout(guest.member(), List.of(), () -> {});
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        if (worldFirst) {
            guest.saved = original;
            guest.health = originalHealth;
        }
        placeCore();
        return diamond;
    }

    @ParameterizedTest
    @CsvSource({"false,false,0,false", "true,false,0,false", "false,true,0,false", "true,true,0,false",
            "true,true,1,false", "true,true,1,true", "true,true,2,false", "true,true,2,true"})
    void returningBeforeTheCoreWasPlacedCannotCarryProofIntoAnotherSiege(
            boolean fallen, boolean worldFirst, int watchWave, boolean landed) {
        var diamond = restoreBeforePlacement(fallen, worldFirst);
        if (watchWave == 0) {
            loseWithoutGuest();
        } else {
            start();
            if (watchWave == 2) {
                earn(HEART, team());
                start();
            }
            guest.spectator = true;
            guest.login(() -> guest.health = new Health(20, 0));
            assertFalse(data.siege().view().orElseThrow().revivals().containsKey(guest.id));
            assertTrue(data.siege().awaitingSafeReturn(guest.id));
            ObserverItems.deliver(data, guest.saved, item -> fail());
            if (landed) {
                finishGuestTransfer();
                var held = new ArrayList<CompoundTag>();
                ObserverItems.deliver(data, guest.saved, item -> {
                    held.add(item);
                    return item;
                });
                assertEquals(List.of(diamond), held);
            }
            assertEquals(0, guest.health.extra());
            data.onLogout(guest.member(), team(), () -> {});
            assertTrue(data.siege().defenderDied(one.member()));
            assertTrue(data.siege().defenderDied(two.member()));
        }
        assertFalse(data.siege().siegeMembers().contains(guest.id));
        assertEquals(Siege.Outcome.DEFEAT, data.siege().finishBattle(team()));
        guest.login(() -> guest.health = new Health(20, 0));
        assertEquals(0, guest.lossesBeforeSync);
        assertEquals(0, guest.losses);
        if (fallen) {
            if (data.siege().awaitingSafeReturn(guest.id)) finishGuestTransfer();
            var delivered = new ArrayList<CompoundTag>();
            ObserverItems.deliver(data, guest.saved, item -> {
                delivered.add(item);
                return null;
            });
            ObserverItems.deliver(data, guest.saved, item -> fail());
            assertEquals(List.of(diamond), delivered);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void consecutiveGrantsSavedBeforeTheWorldProveSeparateLosses(boolean finished) {
        guest.health = new Health(6, 0);
        for (int previous = 0; previous < 2; previous++) {
            start();
            earn(HEART, team());
            var beforeGuest = data.save(new CompoundTag(), null);
            guest.login();
            assertTrue(guest.health.extra() > 0);
            assertEquals(previous, guest.lossesBeforeSync);
            data = SiegeData.load(beforeGuest, ZOMBIES);
            var siege = data.siege();
            assertTrue(siege.pauseIfNeeded(List.of()));
            team().forEach(data::onJoin);
            assertTrue(siege.resume(one.id, siege.battleId(), team()));
            loseWithoutGuest();
            if (previous == 0 || finished) assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team()));
            if (previous == 0) placeNextCore();
        }
        guest.login();
        assertEquals(2, guest.lossesBeforeSync);
        if (!finished) assertEquals(Siege.Outcome.DEFEAT, data.siege().finishBattle(team()));
        guest.login();
        assertEquals(2, guest.losses);
    }

    @Test
    void returningBeforePlacementClosesBothTheAdmissionAndThePreviousIncrease() {
        guest.health = new Health(6, 0);
        var beforeCore = grantAfterPlacement();
        double health = guest.health.health();
        data = SiegeData.load(beforeCore, ZOMBIES);
        guest.login();
        assertEquals(new Health(health, 0), guest.health);
        data.onLogout(guest.member(), List.of(), () -> {});
        placeCore();
        start();
        earn(HEART, team());
        guest.spectator = true;
        guest.login();
        assertFalse(data.siege().siegeMembers().contains(guest.id));
        assertEquals(new Health(health, 0), guest.health);
        guest.spectator = false;
        data.preparationAccessChanged(guest.member());
        assertTrue(guest.health.extra() > 0);
        assertEquals(health + guest.health.extra(), guest.health.health());
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void aReturnCompletedBeforeRollbackCannotAdmitASpectatorOrRemoveItems(boolean watchBattle, boolean worldFirst) {
        var beforeCore = grantAfterPlacement();
        var siege = data.siege();
        var defenders = List.of(one.member(), two.member(), guest.member());
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), defenders));
        assertTrue(siege.defenderDied(guest.member()));
        data.recordObserver(guest.id, guest.saved);
        var diamond = MiningRecoveryTest.inventory("diamond", 1).getCompound(0);
        ObserverItems.hold(guest.saved.getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG), diamond);
        for (var enemy : deploy()) assertTrue(siege.enemyDied(enemy, defenders));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(defenders));
        var revival = siege.view().orElseThrow().revivals().get(guest.id);
        assertTrue(siege.revive(guest.id, core, p -> new ReturnPoint.Landing(true, 0, true, false),
                p -> fail(), p -> true));
        data.recordRevival(guest.id, revival, guest.saved);
        guest.health = new Health(20 + guest.health.extra(), guest.health.extra());
        assertTrue(siege.openVote(defenders));
        var original = guest.saved.copy();
        var originalHealth = guest.health;
        var pending = new ArrayList<CompoundTag>();
        ObserverItems.deliver(data, guest.saved, item -> {
            pending.add(item);
            return item;
        });
        assertEquals(List.of(diamond), pending);

        data = SiegeData.load(beforeCore, ZOMBIES);
        guest.login();
        assertEquals(new Health(20, 0), guest.health);
        assertFalse(data.siege().awaitingSafeReturn(guest.id));
        data.onLogout(guest.member(), List.of(), () -> {});
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        if (worldFirst) {
            guest.saved = original;
            guest.health = originalHealth;
        }
        placeCore();
        start();
        earn(HEART, team());
        start();
        siege = data.siege();
        if (watchBattle) {
            guest.spectator = true;
            guest.login();
            assertFalse(siege.siegeMembers().contains(guest.id));
            assertEquals(new Health(20, 0), guest.health);
        }
        assertTrue(siege.defenderDied(one.member()));
        assertTrue(siege.defenderDied(two.member()));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team()));
        guest.login();
        assertEquals(0, guest.lossesBeforeSync);
        assertEquals(0, guest.losses);
        assertEquals(new Health(20, 0), guest.health);
        var delivered = new ArrayList<CompoundTag>();
        ObserverItems.deliver(data, guest.saved, item -> {
            delivered.add(item);
            return null;
        });
        assertEquals(List.of(diamond), delivered);
        guest.login();
        ObserverItems.deliver(data, guest.saved, item -> fail("duplicate cursor"));
    }

    @Test
    void theFinalHitInsteadOfAPauseAlsoEndsHeartsForTheReconnectingDefender() {
        data = new SiegeData(new Siege(ZOMBIES, Siege.View.preparation(core, 1, wave)));
        var siege = data.siege();
        var baseMax = siege.view().orElseThrow().maxHealth();
        start();
        earn(HEART, team());
        start();
        var strike = new CoreAttack(deploy().getFirst(), core.x(), core.y(), core.z(), cell -> true);
        var present = List.of(one.member());
        assertFalse(data.onLogout(two.member(), present, () -> {}));
        assertTrue(siege.defenderDied(one.member()));
        data.recordObserver(one.id, one.saved);
        assertFalse(siege.pauseAfterCombat(present, () -> siege.strikeCore(0, List.of(strike), present)));
        assertTrue(siege.view().orElseThrow().defeatPending());
        assertEquals(Siege.Outcome.UNDECIDED, data.finishBattle(siege.battleId(), present,
                part -> fail(), (center, assets) -> fail(), false));
        assertEquals(0, one.health.extra());
        assertTrue(two.health.extra() > 0);
        two.bars.clear();
        double health = two.health.health();
        two.login();
        assertEquals(new Health(health, 0), two.health);
        assertTrue(two.bars.getLast().getSiblings().contains(Component.literal(" · ♥ 0.0/" + baseMax)));
        assertEquals(Siege.Outcome.UNDECIDED, data.finishBattle(siege.battleId(), team(),
                part -> fail(), (center, assets) -> fail(), false));
        assertEquals(0, two.health.extra());
        assertEquals(1, two.lossesBeforeSync);
        assertTrue(two.bars.getLast().getSiblings().contains(Component.literal(" · ♥ 0.0/" + baseMax)));
    }

    @Test
    void aPlayerFileFromBeforeTheFirstVisitCanEarnTheNewSiegesHeartOnce() {
        guest.health = new Health(6, 0);
        var beforeCore = grantAfterPlacement();
        data = SiegeData.load(beforeCore, ZOMBIES);
        guest.login();
        data.onLogout(guest.member(), List.of(), () -> {});
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        placeCore();
        start();
        earn(HEART, team());
        guest.saved = new CompoundTag();
        guest.health = new Health(6, 0);
        guest.login();
        var paid = guest.health;
        assertTrue(paid.extra() > 0);
        assertEquals(6 + paid.extra(), paid.health());
        guest.login();
        assertEquals(paid, guest.health);
    }

    private void finishGuestTransfer() {
        var siege = data.siege();
        assertTrue(siege.awaitingSafeReturn(guest.id));
        assertTrue(siege.returnAfterDefeat(guest.id, null, core,
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        data.recordReturn(guest.id, guest.saved);
        DefeatReturn.arrived(data, () -> {}, guest::member, () -> List.of(one.member(), two.member(), guest.member()));
    }

    @Test
    void admissionAfterSafeReturnDuringPreparationGrantsTheNewHeartAndTheNextLoss() {
        restoreBeforePlacement(true, true);
        start();
        earn(HEART, team());
        var siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        guest.login(() -> guest.health = new Health(20, 0));
        assertFalse(siege.returnAfterDefeat(guest.id, null, core, p -> fail(), () -> fail(), p -> fail()));
        assertTrue(siege.resume(one.id, siege.battleId(), team()));
        assertFalse(siege.siegeMembers().contains(guest.id));
        assertEquals(0, guest.health.extra());
        finishGuestTransfer();
        assertTrue(siege.siegeMembers().contains(guest.id));
        assertTrue(guest.health.extra() > 0);
        data.onLogout(guest.member(), team(), () -> {});
        loseWithoutGuest();
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team()));
        guest.login();
        assertEquals(1, guest.lossesBeforeSync);
        assertEquals(1, guest.losses);
        ObserverItems.deliver(data, guest.saved, item -> fail());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void earlyFormat24SpectatorReturnCannotCountTowardsAnotherTeamsDefeat(boolean completed) {
        var diamond = restoreBeforePlacement(true, true);
        start();
        var checkpoint = data.save(new CompoundTag(), null);
        var misplaced = new CompoundTag();
        misplaced.putUUID("player", guest.id);
        misplaced.putLong("battle", data.siege().battleId() + 1);
        misplaced.putLong("sequence", 1);
        misplaced.putBoolean("rollback", true);
        var returns = new net.minecraft.nbt.ListTag();
        returns.add(misplaced);
        checkpoint.put(completed ? "completedRevivals" : "revivals", returns);
        data = SiegeData.load(checkpoint, ZOMBIES);
        var siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.resume(one.id, siege.battleId(), team()));
        assertFalse(siege.view().orElseThrow().revivals().containsKey(guest.id));
        assertFalse(siege.completedRevivals().containsKey(guest.id));
        assertTrue(siege.defenderDied(one.member()));
        assertTrue(siege.defenderDied(two.member()));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team()));
        guest.login(() -> guest.health = new Health(20, 0));
        finishGuestTransfer();
        assertEquals(0, guest.losses);
        var received = new ArrayList<CompoundTag>();
        ObserverItems.deliver(data, guest.saved, item -> {
            received.add(item);
            return null;
        });
        assertEquals(List.of(diamond), received);
    }

    @ParameterizedTest
    @CsvSource({"false,false,false", "false,false,true", "true,false,false", "true,true,false"})
    void earlyFormat24DefeatAfterLandingOnlyChargesActualParticipants(
            boolean admitted, boolean defender, boolean nextCore) {
        var diamond = restoreBeforePlacement(true, true);
        guest.spectator = !admitted;
        guest.login(() -> guest.health = new Health(20, 0));
        finishGuestTransfer();
        var siege = data.siege();
        assertEquals(admitted, siege.siegeMembers().contains(guest.id));
        var defenders = defender ? List.of(one.member(), two.member(), guest.member()) : team();
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), defenders));
        // Recreate 3a6b769 where the rollback return also appeared in the other team's results.
        var oldReturn = new Siege.Revival(siege.battleId() + 1, true, 1);
        data.recordRevival(guest.id, oldReturn, guest.saved);
        siege.restoreRevivals(java.util.Map.of(guest.id, oldReturn));
        data.onLogout(guest.member(), team(), () -> {});
        var strike = new CoreAttack(deploy().getFirst(), core.x(), core.y(), core.z(), cell -> true);
        for (long tick = 0; !siege.view().orElseThrow().defeatPending(); tick += CoreAttack.INTERVAL) {
            assertFalse(siege.strikeCore(tick, List.of(strike), team()).isEmpty());
        }
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team()));
        var outcome = siege.observerOutcomes().get(guest.id);
        assertEquals(oldReturn, outcome.lastReturn());

        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        if (nextCore) placeNextCore();
        guest.health = new Health(14, 0);
        guest.login();
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        guest.login();
        assertEquals(new Health(14, 0), guest.health);
        assertEquals(defender, data.siege().awaitingSafeReturn(guest.id));
        assertEquals(admitted ? 1 : 0, guest.losses);
        assertEquals(outcome, data.siege().observerOutcomes().get(guest.id));
        if (defender) finishGuestTransfer();
        var received = new ArrayList<CompoundTag>();
        ObserverItems.deliver(data, guest.saved, item -> {
            received.add(item);
            return null;
        });
        ObserverItems.deliver(data, guest.saved, item -> fail());
        assertEquals(admitted ? List.of() : List.of(diamond), received);
    }
}
