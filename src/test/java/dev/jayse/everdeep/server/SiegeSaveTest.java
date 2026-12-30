package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SiegeSaveTest {
    private static final UUID DEFENDER = new UUID(1, 2);
    private static final UUID ENEMY = new UUID(2, 3);

    private static CompoundTag battle(int format) {
        var tag = new CompoundTag();
        tag.putInt("format", format);
        tag.putLong("center", 0L);
        tag.putDouble("health", 950);
        tag.putInt("participants", 1);
        tag.putString("stage", "BATTLE");
        tag.putInt("wave", 2);
        tag.putInt("deployed", 1);
        var defenders = new ListTag();
        defenders.add(NbtUtils.createUUID(DEFENDER));
        tag.put("defenders", defenders);
        var group = new CompoundTag();
        group.putString("enemy", "ZOMBIE");
        group.putString("direction", "NORTH");
        group.putInt("count", 1);
        var groups = new ListTag();
        groups.add(group);
        tag.put("groups", groups);
        return tag;
    }

    @Test
    void olderBattleMustWaitForLoadedEnemiesBeforeAnyVictory() {
        var saved = SiegeData.load(battle(2), null);
        assertTrue(saved.awaitingEnemies());
        assertEquals(2, saved.save(new CompoundTag(), null).getInt("format"));
        saved.restoreEnemies(Map.of(Siege.Dimension.OVERWORLD, Set.of(ENEMY)), List.of());
        assertFalse(saved.awaitingEnemies());
        var reloaded = SiegeData.load(saved.save(new CompoundTag(), null), null);
        assertFalse(reloaded.awaitingEnemies());
        assertEquals(1, reloaded.siege().view().orElseThrow().remaining());
        assertTrue(reloaded.siege().enemyDied(ENEMY, List.of()));
    }

    @Test
    void activeRewardVoteSurvivesNativeSaveRoundTrip() {
        var tag = battle(3);
        tag.putString("stage", "REWARD");
        tag.putInt("ticks", 144);
        var votes = new CompoundTag();
        votes.putString(DEFENDER.toString(), "DAMAGE");
        tag.put("votes", votes);
        var earned = new CompoundTag();
        earned.putInt("HEART", 1);
        tag.put("earned", earned);
        tag.putString("last", "HEART");
        var data = SiegeData.load(tag, null);
        var after = SiegeData.load(data.save(new CompoundTag(), null), null).siege().view().orElseThrow();
        assertEquals(144, after.ticksLeft());
        assertEquals(WaveRewards.Bonus.DAMAGE, after.rewards().votes().get(DEFENDER));
        assertEquals(1, after.rewards().count(WaveRewards.Bonus.HEART));
        assertEquals(data.siege().view().orElseThrow(), after);
    }

    @Test
    void aZombieThroughAPortalStillPreventsVictoryWhenLoadingAnOlderBattle() {
        for (var world : List.of(Siege.Dimension.NETHER, Siege.Dimension.END)) {
            var data = SiegeData.load(battle(2), null);
            data.restoreEnemies(Map.of(Siege.Dimension.OVERWORLD, Set.of(), world, Set.of(ENEMY)), List.of());
            var siege = data.siege();
            assertEquals(1, siege.view().orElseThrow().remaining());
            assertTrue(siege.enemyDied(ENEMY, List.of()));
        }
    }

    @Test
    void theFirstPlayerReceivesOnlyTheRecoveredCount() {
        var data = SiegeData.load(battle(2), null);
        var notices = new ArrayList<Participant.Notice>();
        var member = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notices::add);
        data.onJoin(member);
        assertTrue(notices.isEmpty());
        data.restoreEnemies(Map.of(Siege.Dimension.END, Set.of(ENEMY)), List.of(member));
        assertEquals(1, notices.size());
        assertTrue(notices.getFirst().announcement());
        assertEquals(1, notices.getFirst().view().remaining());
    }

    @Test
    void firstModelWaitsTwentyTicksForAnotherHitEvenAfterReloading() {
        var data = SiegeData.load(battle(2), null);
        data.restoreEnemies(Map.of(Siege.Dimension.OVERWORLD, Set.of(ENEMY)), List.of());
        var hits = List.of(new CoreAttack(ENEMY, 0.5, 3.0, 0.5, part -> true));
        assertFalse(data.siege().strikeCore(40, hits, List.of()).isEmpty());
        var restored = SiegeData.load(data.save(new CompoundTag(), null), null).siege();
        assertTrue(restored.strikeCore(40, hits, List.of()).isEmpty());
        assertTrue(restored.strikeCore(59, hits, List.of()).isEmpty());
        assertEquals(data.siege().view().orElseThrow().health(), restored.view().orElseThrow().health());
        assertFalse(restored.strikeCore(60, hits, List.of()).isEmpty());
        assertEquals(940, restored.view().orElseThrow().health());
    }

    @Test
    void aSavedDeathEndsOnlyOnceAndOldWaveEntitiesStayExpiredAcrossRestarts() {
        var data = SiegeData.load(battle(2), null);
        data.restoreEnemies(Map.of(Siege.Dimension.END, Set.of(ENEMY)), List.of());
        var wave = data.siege().battleId();
        assertTrue(data.siege().defenderDied(DEFENDER));
        var restored = SiegeData.load(data.save(new CompoundTag(), null), null);
        assertEquals(Siege.Outcome.DEFEAT, restored.siege().finishBattle(List.of()));
        var after = SiegeData.load(restored.save(new CompoundTag(), null), null).siege();
        assertTrue(after.view().isEmpty());
        assertTrue(after.expired(wave));
        assertNotEquals(wave, after.battleId());
        assertEquals(Siege.Outcome.UNDECIDED, after.finishBattle(List.of()));
    }
}
