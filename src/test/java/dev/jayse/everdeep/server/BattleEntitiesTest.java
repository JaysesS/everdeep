package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class BattleEntitiesTest {
    @Test
    void aHiddenSectionCanBecomeVisibleAgainWithoutAnotherJoinEvent() {
        var center = new Cell(0, 1, 0);
        var wave = Wave.announce(1, 1, center, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(center, 900, wave));
        var defender = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        var team = List.of(defender);
        siege.advance(wave.preparationTicks(), team);
        long id = siege.battleId();
        var loaded = new ArrayList<>(List.of("overworld", "nether", "arrow", "cow"));
        var removed = new ArrayList<String>();
        var entities = new BattleEntities<String>(object -> {
            loaded.remove(object);
            removed.add(object);
        });
        for (String entity : loaded) {
            assertTrue(entities.join(entity, entity.equals("cow") ? 0 : id, siege));
        }

        assertEquals(3, entities.loaded().size());
        siege.defenderDied(defender.id());
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        entities.removeExpired(siege);
        assertEquals(List.of("cow"), loaded);
        assertFalse(entities.join("reloaded projectile", id, siege));
        entities.removeExpired(siege);
        assertEquals(4, removed.size());
    }

    @Test
    void aPassengerAlreadyRestoredFromNbtCannotKeepAnOrdinaryMinecartOccupied() {
        var ended = new Siege(ZOMBIES, null, 2);
        var passengers = new ArrayList<>(List.of("old wave zombie"));
        var discarded = new ArrayList<String>();
        var entities = new BattleEntities<String>(object -> {
            discarded.add(object);
            passengers.remove(object);
        });
        assertTrue(entities.join("minecart", Siege.NO_BATTLE, ended));
        assertFalse(entities.join(passengers.getFirst(), 1, ended));
        assertTrue(passengers.isEmpty());
        assertEquals(List.of("old wave zombie"), discarded);
        assertTrue(entities.loaded().isEmpty());
    }
}
