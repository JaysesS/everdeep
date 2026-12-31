package dev.jayse.everdeep.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CreativeArtifactsTest {
    @Test
    void aCreativeSwapReleasesAnArtifactOrFilledBagBeforeVanillaSendsTheDestinationFirst() {
        var before = new ArrayList<>(Collections.nCopies(46, ""));
        before.set(36, "bag with feather");
        before.set(9, "stone");
        var now = new ArrayList<>(before);
        Collections.swap(now, 36, 9);
        var releases = new ArrayList<Integer>();
        CreativeArtifacts.releaseMoved(before, now, item -> item.startsWith("bag"), String::equals, releases::add);
        assertEquals(List.of(36), releases);

        releases.clear();
        before.set(9, "bag with ward");
        now.set(36, "bag with ward");
        CreativeArtifacts.releaseMoved(before, now, item -> item.startsWith("bag"), String::equals, releases::add);
        assertEquals(List.of(9, 36), releases);
    }

    @Test
    void copyingOrUpdatingContentsNeverClearsAnExistingBag() {
        var before = new ArrayList<>(Collections.nCopies(46, ""));
        before.set(40, "bag with feather");
        var now = new ArrayList<>(before);
        now.set(11, "bag with feather");
        CreativeArtifacts.releaseMoved(before, now, item -> !item.isEmpty(), String::equals, i -> fail());
        now.set(11, "");
        now.set(40, "bag with feather and coal");
        CreativeArtifacts.releaseMoved(before, now, item -> !item.isEmpty(), String::equals, i -> fail());
    }
}
