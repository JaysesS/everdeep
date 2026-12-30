package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BattleEntitiesTest {
    @Test
    void aHiddenSectionCanBecomeVisibleAgainWithoutAnotherJoinEvent() {
        var center = new Cell(0, 1, 0);
        var wave = Wave.announce(1, 1, center);
        var siege = new Siege(Siege.View.preparation(center, 900, wave));
        var defender = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        var team = List.of(defender);
        siege.advance(wave.preparationTicks(), team);
        long id = siege.battleId();
        var entities = new BattleEntities<String>();
        var loaded = new ArrayList<>(List.of("overworld", "nether", "arrow", "cow"));
        for (String entity : loaded) {
            assertTrue(entities.join(entity, entity.equals("cow") ? 0 : id, siege));
        }

        assertEquals(3, entities.loaded().size());
        siege.defenderDied(defender.id());
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        entities.removeExpired(siege, loaded::remove);
        assertEquals(List.of("cow"), loaded);
        assertFalse(entities.join("reloaded projectile", id, siege));
        entities.removeExpired(siege, ignored -> fail("Removed twice"));
    }
}
