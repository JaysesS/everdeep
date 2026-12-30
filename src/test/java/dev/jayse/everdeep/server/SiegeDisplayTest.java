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

class SiegeDisplayTest {
    @Test
    void hiddenChatStillReceivesTheFullAnnouncementOnJoinAndAtBattleStart() {
        var center = new Cell(1, 66, 1);
        var wave = Wave.announce(1, 1, center);
        var preparation = Siege.View.preparation(center, 1000, wave);
        var siege = new Siege(preparation);
        var shown = new ArrayList<Siege.View>();
        var player = new Participant(new UUID(1, 2), Siege.Dimension.END, true, false,
                new SiegeDisplay(shown::add, ignored -> {}));
        siege.onJoin(player);
        assertEquals(List.of(preparation), shown);
        siege.advance(preparation.ticksLeft(), List.of(player));
        assertEquals(Siege.Stage.BATTLE, shown.getLast().stage());
        assertEquals(wave.groups(), shown.getLast().wave().groups());
        shown.clear();
        siege.onJoin(player);
        assertEquals(List.of(siege.view().orElseThrow()), shown);
    }
}
