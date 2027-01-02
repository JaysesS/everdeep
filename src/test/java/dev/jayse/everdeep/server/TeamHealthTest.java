package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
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
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.WaveRewards.Bonus.*;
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
        Health health;
        boolean spectator;
        boolean restoreOnPreparation;

        Player(int number, Siege.Dimension world, double health) {
            this.id = new UUID(7, number);
            this.world = world;
            this.health = new Health(health, 0);
        }

        Participant member() {
            return new Participant(id, world, true, spectator, notice ->
                    display.deliver(data, notice, this::member, () -> {
                        if (restoreOnPreparation && notice.view().stage() == Siege.Stage.PREPARATION) {
                            spectator = false;
                            data.siege().admit(member());
                        }
                    }, () -> {
                        health = data.siege().applyHearts(id, health.health(), health.extra(), health.extra(), true)
                                .orElse(health);
                    }, () -> {}));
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

    private void earn(Bonus bonus, List<Participant> present) {
        var siege = data.siege();
        var enemies = new ArrayList<UUID>();
        assertTrue(siege.deploy(group -> {
            enemies.add(new UUID(siege.battleId(), enemies.size() + 1));
            return enemies.getLast();
        }));
        for (var enemy : enemies) assertTrue(siege.enemyDied(enemy, present));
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
        for (var player : team()) {
            assertTrue(siege.returnAfterDefeat(player.id(), null, core,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        }
        var site = new Siege.Site() {
            @Override public boolean freeAndSupported(Cell part) { return true; }
            @Override public boolean install(List<Cell> parts) { return true; }
        };
        var target = new Siege.Target(core, new Cell(3, 72, 7));
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, site, team()));
        assertEquals(1000, siege.view().orElseThrow().maxHealth());
        assertEquals(1000, siege.view().orElseThrow().health());
        assertEquals(0, one.health.extra());
        assertEquals(0, two.health.extra());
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
        data.onJoin(guest.member());
        assertFalse(data.siege().siegeMembers().contains(guest.id));
        assertEquals(new Health(18, 0), guest.health);
    }
}
