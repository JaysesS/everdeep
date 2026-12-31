package dev.jayse.everdeep.client;

import dev.jayse.everdeep.gear.ArtifactTransfers;
import dev.jayse.everdeep.network.CreativeMove;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CreativeArtifactsTest implements Artifacts.Inventory<String> {
    private static final String BAG = "bag with feather and coal";
    private static final int CURSOR = 46;
    private final List<String> server = new ArrayList<>(Collections.nCopies(47, ""));

    @Override public int slots() { return server.size(); }
    @Override public String item(int slot) { return server.get(slot); }
    @Override public boolean isBag(String stack) { return stack.startsWith("bag"); }
    @Override public List<String> contents(String stack) {
        return stack.contains("feather") ? List.of("feather", "coal") : List.of("stone");
    }
    @Override public int count(String stack) { return 1; }
    @Override public Artifacts.Kind artifact(String stack) {
        return stack.equals("feather") ? Artifacts.Kind.FEATHER : null;
    }
    @Override public GearRarity rarity(String stack) { return GearRarity.LEGENDARY; }

    private CreativeMove<String> action(List<String> after) {
        return CreativeArtifacts.changes(server, after, s -> isBag(s) || artifact(s) != null, String::equals);
    }

    private boolean apply(CreativeMove<String> move) {
        return ArtifactTransfers.creativeMove(this, move, i -> i, String::equals, server::set);
    }

    @Test
    void loadingASavedHotbarOrSwappingBagsCanMoveTheFeatherFromTheLastSlotToTheFirst() {
        server.set(44, BAG);
        var now = new ArrayList<>(server);
        Collections.swap(now, 36, 44);
        assertTrue(apply(action(now)));
        assertEquals(now, server);
        server.set(9, "bag with stone");
        now = new ArrayList<>(server);
        Collections.swap(now, 36, 9);
        assertTrue(apply(action(now)));
        assertEquals(now, server);
    }

    @Test
    void creativeCursorPreventsGroundPickupUntilTheBagIsPutBack() {
        server.set(10, BAG);
        var now = new ArrayList<>(server);
        Collections.swap(now, 10, CURSOR);
        assertTrue(apply(action(now)));
        assertFalse(Siege.canCarry(this, "feather", -1));
        assertEquals(0, Siege.artifacts(this).damage(Artifacts.Harm.FALL, 100));
        Collections.swap(now, CURSOR, 11);
        assertTrue(apply(action(now)));
        assertEquals(now, server);
        assertEquals(BAG, server.get(11));
    }

    @Test
    void duplicateOrStaleCreativeChangesAreRefusedAsAWhole() {
        server.set(40, BAG);
        var now = new ArrayList<>(server);
        now.set(11, "feather");
        now.set(40, "");
        now.set(41, BAG);
        assertFalse(apply(action(now)));
        assertEquals(BAG, server.get(40));
        assertEquals("", server.get(11));
        assertEquals("", server.get(41));
        now.set(11, "");
        var sent = action(now);
        server.set(41, "coal");
        assertFalse(apply(sent));
        assertEquals("coal", server.get(41));
        assertEquals(BAG, server.get(40));
    }

    @Test
    void ordinaryCreativeActionsUseTheUsualSlotPackets() {
        server.set(40, BAG);
        var now = new ArrayList<>(server);
        now.set(11, "stone");
        assertNull(action(now));
    }
}
