package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BreachSaveTest {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell wall = new Cell(-4, 71, 6);
    private final Breach.Block ore = Breach.Block.of("minecraft:iron_ore", 3);
    private final Wave wave = Wave.announce(1, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Participant player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
    private final List<Participant> team = List.of(player);
    private final Breach.World world = mock(Breach.World.class);
    private final UUID enemy = new UUID(2, 1);
    private final List<Breach.Blow> hit = List.of(new Breach.Blow(enemy, wall));

    @BeforeEach
    void damageOre() {
        when(world.block(wall)).thenReturn(ore);
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        assertTrue(siege.breach(1000, hit, world));
        assertEquals(55, siege.remaining(wall, ore));
    }

    @ParameterizedTest
    @ValueSource(longs = {1000, 400})
    void savedWallAndAttackIntervalSurvivePauseAndClockRollback(long time) {
        assertTrue(siege.pauseIfNeeded(List.of()));
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        var loaded = SiegeData.load(saved, ZOMBIES, time).siege();
        assertTrue(loaded.paused());
        assertEquals(55, loaded.remaining(wall, ore));
        assertTrue(loaded.resume(player.id(), loaded.battleId(), team));
        var attack = new CoreAttack(enemy, -3.5, 71, 0.5, part -> true);
        assertTrue(loaded.strikeCore(time + 19, List.of(attack), team).isEmpty());
        assertFalse(loaded.breach(time + 19, hit, world));
        assertTrue(loaded.breach(time + 20, hit, world));
        assertEquals(50, loaded.remaining(wall, ore));
        assertTrue(loaded.strikeCore(time + 20, List.of(attack), team).isEmpty());
        assertEquals(core, loaded.strikeCore(time + 40, List.of(attack), team).get(enemy));
        assertFalse(loaded.breach(time + 40, hit, world));
    }

    @Test
    void previousFormatHasNoWallDamageAndKeepsTheEnemy() {
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        saved.putInt("format", 8);
        saved.remove("breaches");
        var loaded = SiegeData.load(saved, ZOMBIES).siege();
        assertEquals(60, loaded.remaining(wall, ore));
        assertTrue(loaded.breach(1020, hit, world));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyAFinishedBattleClearsDamage(boolean victory) {
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertEquals(55, siege.remaining(wall, ore));
        if (victory) {
            for (var id : siege.view().orElseThrow().enemies()) assertTrue(siege.enemyDied(id, team));
        } else {
            assertTrue(siege.defenderDied(player));
        }
        assertEquals(victory ? Siege.Outcome.VICTORY : Siege.Outcome.DEFEAT, siege.finishBattle(team));
        assertEquals(60, siege.remaining(wall, ore));
    }
}
