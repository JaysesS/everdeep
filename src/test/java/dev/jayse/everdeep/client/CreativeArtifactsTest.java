package dev.jayse.everdeep.client;

import dev.jayse.everdeep.siege.CreativeTransfer;
import dev.jayse.everdeep.network.CreativeMove;
import dev.jayse.everdeep.network.CreativePickup;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;
import static dev.jayse.everdeep.siege.CreativeTransfer.Action.*;
import static dev.jayse.everdeep.siege.CreativeTransfer.Result.*;

class CreativeArtifactsTest implements Artifacts.Inventory<String> {
    private static final String BAG = "bag with feather and coal";
    private static final int CURSOR = 41;
    private final CreativeTransfer session = Siege.creativeTransfers();
    private long sequence;
    private final List<String> server = new ArrayList<>(Collections.nCopies(42, ""));

    @Override public int slots() { return server.size(); }
    @Override public String item(int slot) { return server.get(slot); }
    @Override public boolean isBag(String stack) { return stack.startsWith("bag"); }
    @Override public boolean otherStorage(String stack) {
        return stack.startsWith("chest") || stack.equals("empty bundle") || stack.startsWith("bag with hidden");
    }
    @Override public List<String> contents(String stack) {
        if (stack.equals("empty bundle")) return List.of();
        if (stack.equals("chest with bag")) return List.of(BAG);
        return stack.contains("feather") ? List.of("feather", "coal") : List.of("stone");
    }
    @Override public List<String> accessibleContents(String bag) {
        return bag.startsWith("bag with hidden") ? List.of("coal") : contents(bag);
    }
    @Override public int count(String stack) { return stack.isEmpty() ? 0 : 1; }
    @Override public Artifacts.Kind artifact(String stack) {
        return stack.equals("feather") ? Artifacts.Kind.FEATHER : null;
    }
    @Override public GearRarity rarity(String stack) { return GearRarity.LEGENDARY; }

    private CreativeMove<String> action(List<String> after) {
        return action(after, EDIT);
    }

    private CreativeMove<String> action(List<String> after, CreativeTransfer.Action type) {
        return new CreativeMove<>(++sequence, type, CreativeArtifacts.changes(server, after, String::equals));
    }

    private final List<String> drops = new ArrayList<>();

    private CreativeTransfer.Result transfer(CreativeMove<String> move, boolean restricted) {
        return session.apply(this, move.number(), move.action(), move.changes(), restricted, String::equals,
                server::set, change -> drops.add(change.before()));
    }

    private boolean apply(CreativeMove<String> move) {
        return transfer(move, false) == APPLIED;
    }

    @Test
    void loadingASavedHotbarOrSwappingBagsCanMoveTheFeatherFromTheLastSlotToTheFirst() {
        server.set(8, BAG);
        var now = new ArrayList<>(server);
        Collections.swap(now, 0, 8);
        assertTrue(apply(action(now)));
        assertEquals(now, server);
        server.set(9, "bag with stone");
        now = new ArrayList<>(server);
        Collections.swap(now, 0, 9);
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
        now.set(34, BAG);
        assertFalse(apply(action(now)));
        assertEquals(BAG, server.get(40));
        assertEquals("", server.get(11));
        assertEquals("", server.get(34));
        now.set(11, "");
        var sent = action(now);
        server.set(34, "coal");
        assertFalse(apply(sent));
        assertEquals("coal", server.get(34));
        assertEquals(BAG, server.get(40));
    }

    @Test
    void aStaleBagSwapLeavesTheDiamondOnTheCursorAfterAutomaticPickup() {
        server.set(9, "diamond");
        server.set(10, "bag with feather");
        var client = new ArrayList<>(server);
        Collections.swap(client, 9, CURSOR);
        var pickup = action(client);
        assertNotNull(pickup);
        assertTrue(apply(pickup));
        Collections.swap(client, CURSOR, 10);
        var swap = action(client);
        server.set(10, BAG);
        assertEquals(STALE, transfer(swap, false));
        assertEquals("diamond", server.get(CURSOR));
        assertEquals("", server.get(9));
        assertEquals(BAG, server.get(10));
    }

    @Test
    void aCreativePanelOrCursorMoveWaitsForManualResume() {
        server.set(8, BAG);
        var client = new ArrayList<>(server);
        Collections.swap(client, 8, 0);
        var load = action(client);
        assertEquals(LOCKED, transfer(load, true));
        assertEquals(BAG, server.get(8));
        assertEquals("", server.get(0));
        Collections.swap(client, 0, CURSOR);
        assertEquals(LOCKED, transfer(action(client), true));
        assertEquals("", server.get(CURSOR));
        Collections.swap(client, CURSOR, 0);
        assertEquals(APPLIED, transfer(action(client), false));
        assertEquals(BAG, server.get(0));
    }

    @Test
    void aCreativeDropOnlyReleasesTheCurrentBagOnce() {
        server.set(9, "bag with feather");
        var client = new ArrayList<>(server);
        client.set(9, "");
        var stale = action(client, DROP);
        server.set(9, BAG);
        assertEquals(STALE, transfer(stale, false));
        assertEquals(BAG, server.get(9));
        var current = action(client, DROP);
        assertEquals(LOCKED, transfer(current, true));
        assertTrue(drops.isEmpty());
        current = action(client, DROP);
        assertEquals(APPLIED, transfer(current, false));
        assertEquals(REPEATED, transfer(current, false));
        assertEquals("", server.get(9));
        server.set(9, BAG);
        assertEquals(REPEATED, transfer(current, false));
        assertEquals(BAG, server.get(9));
        assertEquals(List.of(BAG), drops);
        assertTrue(apply(action(client, DROP)));
        assertEquals(List.of(BAG, BAG), drops);
    }

    @Test
    void creativePickBlockMovesTheDisplacedBagIntoTheFreePocketAndCanSwapItBack() {
        server.set(0, BAG);
        for (int i = 1; i <= 8; i++) server.set(i, "stone");
        var client = new ArrayList<>(server);
        client.set(9, client.set(0, "planks"));
        assertTrue(apply(action(client, PICK)));
        assertEquals(client, server);
        Collections.swap(client, 9, 0);
        assertTrue(apply(action(client, PICK)));
        assertEquals(client, server);
    }

    @Test
    void controlPickBlockCannotSmuggleAnArtifactOrBagInsideAChest() {
        server.set(9, "feather");
        for (var chest : List.of("chest with bag", "chest with feather")) {
            var client = new ArrayList<>(server);
            client.set(0, chest);
            assertEquals(CONFLICT, transfer(action(client), false));
            assertEquals("", server.get(0));
        }
        assertTrue(Siege.canCarry(this, "chest with stone", -1));
        assertTrue(Siege.canCarry(this, "empty chest", -1));
    }

    @Test
    void threeHotbarsBeforeAnyReplyConvergeOnTheLastAcceptedBag() {
        server.set(40, "feather");
        var client = new ArrayList<>(server);
        var baseline = new ArrayList<>(server);
        var requests = new ArrayList<CreativeMove<String>>();
        for (String item : List.of(BAG, "", "bag with stone")) {
            var before = new ArrayList<>(client);
            client.set(0, item);
            requests.add(new CreativeMove<>(++sequence, EDIT, CreativeArtifacts.changes(before, client, String::equals)));
        }
        var replies = new ArrayList<CreativePickup<String>>();
        for (var move : requests) {
            apply(move);
            move.reply(this, i -> i, replies::add);
        }
        for (var packet : replies) packet.apply(client::set, baseline, item -> item);
        assertEquals("bag with stone", server.get(0));
        assertEquals(server, client);
        assertEquals(server, baseline);
    }

    @Test
    void closingThenImmediatelyReopeningCreativeClearsAPreviousCursorReply() {
        server.set(0, BAG);
        var client = new ArrayList<>(server);
        var lastSlots = new ArrayList<>(server);
        var moved = new ArrayList<>(client);
        Collections.swap(moved, 0, CURSOR);
        var request = action(moved);
        assertTrue(apply(request));
        var replies = new ArrayList<CreativePickup<String>>();
        request.reply(this, i -> i, replies::add);
        // Vanilla returns the cursor and synchronizes the personal slot. A reopened
        // creative screen ignores its separate cursor-clear packet.
        Collections.swap(server, 0, CURSOR);
        replies.add(new CreativePickup<>(0, server.get(0)));
        replies.add(CreativePickup.cursor(server.get(CURSOR)));
        for (var reply : replies) {
            reply.apply(client::set, lastSlots, item -> item, item -> client.set(CURSOR, item));
        }
        assertEquals("", client.get(CURSOR));
        assertEquals(BAG, client.get(0));
        assertEquals(server, client);
    }

    @Test
    void shiftDeleteWithAStaleBagLeavesAllPersonalItemsAndTheCursorUntouched() {
        server.set(0, "stone");
        server.set(9, "bag with feather");
        server.set(CURSOR, "diamond");
        var clear = new CreativeMove<>(++sequence, EDIT, CreativeArtifacts.clear(server, "", String::equals));
        server.set(9, BAG);
        assertEquals(STALE, transfer(clear, false));
        assertEquals("stone", server.get(0));
        assertEquals(BAG, server.get(9));
        assertEquals("diamond", server.get(CURSOR));
        assertTrue(apply(new CreativeMove<>(++sequence, EDIT, CreativeArtifacts.clear(server, "", String::equals))));
        assertEquals("", server.get(0));
        assertEquals("", server.get(9));
        assertEquals("diamond", server.get(CURSOR));
        assertTrue(drops.isEmpty());
    }

    @Test
    void qOverAPersonalSlotRequiresAnActualRemovalEvenWhenTheCursorIsOccupied() {
        server.set(0, BAG);
        server.set(CURSOR, "stone");
        CreativeArtifacts.predict(() -> assertTrue(CreativeArtifacts.capture(-1)));
        assertFalse(CreativeArtifacts.capture(-1));
        assertEquals(STALE, transfer(action(new ArrayList<>(server), DROP), false));
        assertTrue(drops.isEmpty());
        assertEquals(BAG, server.get(0));
    }

    @Test
    void aDropWithAnUnchangedBagOrAReplacementCannotReleaseAnotherCopy() {
        server.set(0, BAG);
        for (String after : List.of(BAG, "stone")) {
            var change = new CreativeTransfer.Change<>(0, BAG, after);
            assertEquals(STALE, transfer(new CreativeMove<>(++sequence, DROP, List.of(change)), false));
            assertEquals(BAG, server.get(0));
            assertTrue(drops.isEmpty());
        }
    }

    @Test
    void accessibleFeatherStillWorksWhenTheBagAlsoHasAnExtraComponent() {
        var savedBag = "bag with feather and empty bundle";
        assertTrue(Siege.canCarry(this, savedBag, -1));
        server.set(40, savedBag);
        assertFalse(Siege.canCarry(this, "feather", -1));
        assertEquals(0, Siege.artifacts(this).damage(Artifacts.Harm.FALL, 10));
    }

    @Test
    void aFeatherInExtraStorageCannotBecomeActiveOrAllowASecondOneAfterLoad() {
        var savedBag = "bag with hidden feather";
        assertFalse(Siege.canCarry(this, savedBag, -1));
        server.set(40, savedBag);
        assertFalse(Siege.canCarry(this, "feather", -1));
        assertEquals(10, Siege.artifacts(this).damage(Artifacts.Harm.FALL, 10));
        var client = new ArrayList<>(server);
        client.set(0, "feather");
        assertEquals(CONFLICT, transfer(action(client), false));
        client.set(40, "");
        assertTrue(apply(action(client)));
        assertEquals(0, Siege.artifacts(this).damage(Artifacts.Harm.FALL, 10));
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty bundle", "empty furnace"})
    void pickBlockCanReplaceVanillaItemsOnAFullHotbar(String held) {
        Collections.fill(server.subList(0, 36), "stone");
        server.set(0, held);
        var client = new ArrayList<>(server);
        client.set(0, "planks");
        assertTrue(apply(action(client, PICK)));
        assertEquals(client, server);
    }

    @Test
    void repeatingAHotbarDoesNotEchoAnUnchangedBagOrOverwriteNewerItems() {
        server.set(8, "bag with feather");
        var before = new ArrayList<>(server);
        var after = new ArrayList<>(before);
        server.set(8, BAG);
        assertTrue(CreativeArtifacts.changes(before, after, String::equals).isEmpty());
        after.set(0, "stone");
        var save = new CreativeMove<>(++sequence, EDIT, CreativeArtifacts.changes(before, after, String::equals));
        assertTrue(apply(save));
        assertEquals(BAG, server.get(8));
        assertEquals("stone", server.get(0));
        after.set(8, "planks");
        assertEquals(STALE, transfer(new CreativeMove<>(++sequence, EDIT,
                CreativeArtifacts.changes(before, after, String::equals)), false));
        assertEquals(BAG, server.get(8));
    }

    @Test
    void serverRejectsPickBlockThatWouldOverwriteTheBagWithoutMovingIt() {
        Collections.fill(server.subList(0, 36), "stone");
        server.set(0, BAG);
        var client = new ArrayList<>(server);
        client.set(0, "planks");
        assertEquals(NO_SPACE, transfer(action(client, PICK), false));
        assertEquals(BAG, server.get(0));
        assertTrue(apply(action(client)));
        assertEquals("planks", server.get(0));
    }

    @Test
    void copiedBlockIsCheckedWithServerSideContentsBeforeAnySlotChanges() {
        server.set(9, "feather");
        var client = new ArrayList<>(server);
        client.set(0, "chest at coordinates");
        for (String real : List.of("chest with bag", "chest with feather", "chest with stone")) {
            var pick = action(client, PICK).resolve(stack -> stack.equals("chest at coordinates") ? real : stack);
            if (real.equals("chest with stone")) {
                assertTrue(apply(pick));
                assertEquals(real, server.get(0));
            } else {
                assertEquals(CONFLICT, transfer(pick, false));
                assertEquals("", server.get(0));
                assertEquals("feather", server.get(9));
            }
        }
    }
}
