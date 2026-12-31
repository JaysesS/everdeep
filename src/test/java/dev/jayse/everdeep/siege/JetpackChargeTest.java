package dev.jayse.everdeep.siege;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class JetpackChargeTest {
    private final Siege siege = new Siege(ZOMBIES);
    private final Participant player = new Participant(new UUID(47, 1), MINING, true, false, notice -> {});

    @ParameterizedTest
    @CsvSource({"COMMON,8", "UNCOMMON,10", "RARE,12", "EPIC,14", "LEGENDARY,16"})
    void scenario47FirstModelOneTickOfThrustReturnsAfterTwoTicksOfSupport(GearRarity rarity, int seconds) {
        var full = new Jetpack(rarity, 0);
        var pack = full;
        while (pack.remaining() > 0) pack = siege.thrust(player, pack, true, true).orElseThrow().pack();
        assertTrue(siege.thrust(player, pack, true, true).isEmpty());
        for (int tick = 1; tick <= seconds * 20; tick++) {
            pack = siege.recharge(player, pack, true, false).orElseThrow();
            assertEquals(tick / 2, pack.remaining());
            if (tick == 1) assertTrue(siege.thrust(player, pack, true, true).isEmpty());
            if (tick == 2) assertEquals(0, siege.thrust(player, pack, true, true).orElseThrow().pack().remaining());
        }
        assertEquals(full, pack);
        assertTrue(siege.recharge(player, pack, true, false).isEmpty());
    }

    @Test
    void theFirstHalfOfAChargeStaysOnTheSamePackAcrossInterruptions() {
        var empty = new Jetpack(GearRarity.COMMON, 80);
        var first = siege.recharge(player, empty, true, false).orElseThrow();
        assertTrue(siege.recharge(player, null, true, false).isEmpty());
        assertTrue(siege.recharge(player, first, false, false).isEmpty());
        assertTrue(siege.recharge(player, first, true, true).isEmpty());
        var spare = siege.recharge(player, empty, true, false).orElseThrow();
        assertEquals(0, spare.remaining());
        assertEquals(1, siege.recharge(player, first, true, false).orElseThrow().remaining());
    }

    @Test
    void noChargeDuringAPauseOrWhileWaitingForReturn() {
        var empty = new Jetpack(GearRarity.COMMON, 80);
        var waiting = new Participant(player.id(), MINING, true, false, true, notice -> {}, () -> {});
        assertTrue(siege.recharge(waiting, empty, true, false).isEmpty());
        var core = new Cell(0, 68, 0);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var active = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        assertTrue(active.pauseIfNeeded(List.of()));
        assertTrue(active.recharge(player, empty, true, false).isEmpty());
        assertTrue(active.resume(player.id(), active.battleId(), List.of(player)));
        assertTrue(active.recharge(player, empty, true, false).isPresent());
    }
}
