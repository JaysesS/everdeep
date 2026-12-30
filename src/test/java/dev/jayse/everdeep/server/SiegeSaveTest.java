package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.WaveRewards;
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
        saved.restoreEnemies(java.util.Set.of(ENEMY));
        assertFalse(saved.awaitingEnemies());
        var reloaded = SiegeData.load(saved.save(new CompoundTag(), null), null);
        assertFalse(reloaded.awaitingEnemies());
        assertEquals(1, reloaded.siege().view().orElseThrow().remaining());
        assertTrue(reloaded.siege().enemyDied(ENEMY, java.util.List.of()));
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
        assertEquals(2, after.rewards().extraHealth());
        assertEquals(data.siege().view().orElseThrow(), after);
    }
}
