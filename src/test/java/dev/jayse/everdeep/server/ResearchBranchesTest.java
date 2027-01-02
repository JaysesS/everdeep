package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.ResearchPackets.Menu;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.PermanentRewards;
import dev.jayse.everdeep.siege.Research.Branch;
import dev.jayse.everdeep.siege.Research.Technology;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.Research.Technology.*;
import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ResearchBranchesTest {
    private Siege siege = world(15);
    private final List<Menu> left = new ArrayList<>();
    private final List<Menu> right = new ArrayList<>();
    private final Participant one = player(1, OVERWORLD, left);
    private final Participant two = player(2, MINING, right);
    private final List<Participant> team = List.of(one, two);

    private Siege world(int points) {
        return new Siege(ZOMBIES, null, 2, new Siege.History(1, 0, 0, 0, Set.of(), points), Set.of());
    }

    private Participant player(int id, Siege.Dimension world, List<Menu> menus) {
        var member = new Participant(new UUID(1, id), world, true, false, n -> {});
        return new Participant(member.id(), world, true, false, notice -> {
            assertFalse(RecipeAccess.refreshAfter(notice));
            if (notice.research()) menus.add(Menu.from(siege, member, false));
        });
    }

    private void blocked(Technology tech, Technology... missing) {
        var before = siege.research();
        var menu = Menu.from(siege, two, true);
        assertFalse(menu.available(tech));
        assertEquals(Set.of(missing), Set.copyOf(menu.missing(tech)));
        assertFalse(siege.propose(before.revision(), one.id(), tech, team));
        assertEquals(before, siege.research());
        assertEquals(menu, Menu.from(siege, one, true));
    }

    private void study(Technology tech, int cost) {
        var menu = Menu.from(siege, two, true);
        assertTrue(menu.available(tech));
        assertEquals(cost, tech.price());
        assertTrue(menu.missing(tech).isEmpty());
        assertTrue(siege.propose(menu.revision(), two.id(), tech, team));
        long vote = siege.research().revision();
        assertTrue(siege.voteResearch(vote, one.id(), true, 1, team));
        assertEquals(menu.points(), siege.history().researchPoints());
        assertTrue(siege.voteResearch(vote, two.id(), true, 1, team));
        assertFalse(siege.voteResearch(vote, two.id(), true, 1, team));
        assertEquals(left.getLast(), right.getLast());
        assertEquals(menu.points() - cost, left.getLast().points());
        assertTrue(left.getLast().learned().contains(tech.name()));
        assertFalse(left.getLast().available(tech));
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        siege = SiegeData.load(saved, ZOMBIES).siege();
        assertEquals(left.getLast(), Menu.from(siege, two, false));
        assertFalse(siege.voteResearch(vote, two.id(), true, 1, team));
    }

    @ParameterizedTest
    @CsvSource({"ARROW_FEED,FORTIFICATION,LONG_SHOT", "ARROW_FEED,LONG_SHOT,FORTIFICATION",
            "FIELD_REPAIR,STRONG_SHELL,FORTIFICATION", "FIELD_REPAIR,FORTIFICATION,STRONG_SHELL"})
    void bothBranchesAreRequiredInEitherOrder(Technology target, Technology first, Technology second) {
        blocked(target, first, second);
        study(first, 1);
        blocked(target, second);
        study(second, 1);
        study(target, 2);
        assertEquals(11, siege.history().researchPoints());
        assertEquals(Set.of(first, second, target), siege.research().learned());
    }

    @Test
    void allTenTogetherUseFifteenPointsAndGrantNoRecipeEvenAfterReload() {
        assertEquals(5, Branch.values().length);
        var all = new HashSet<Technology>();
        for (var branch : Branch.values()) {
            assertTrue(all.add(branch.first()));
            assertTrue(all.add(branch.second()));
            assertTrue(Menu.from(siege, one, false).missing(branch.second()).contains(branch.first()));
        }
        assertEquals(Set.of(Technology.values()), all);
        blocked(GUIDANCE, LONG_SHOT);
        blocked(SUPPLY, RESERVES);
        blocked(QUICK_RETURN, RETURN);
        for (var tech : List.of(RETURN, RESERVES, STRONG_SHELL, FORTIFICATION, LONG_SHOT)) study(tech, 1);
        for (var tech : List.of(SUPPLY, GUIDANCE, FIELD_REPAIR, ARROW_FEED, QUICK_RETURN)) study(tech, 2);
        var newcomer = player(3, END, new ArrayList<>());
        siege.onJoin(newcomer, List.of(one, two, newcomer));
        assertEquals(left.getLast(), Menu.from(siege, newcomer, false));
        assertEquals(0, siege.history().researchPoints());
        assertEquals(all, siege.research().learned());
        assertTrue(siege.permanent().unlocked().isEmpty());
        PermanentRewards.RECIPES.keySet().forEach(id -> assertFalse(siege.canCraft(id)));
    }

    @Test
    void onePointIsNotEnoughForTheSecondTierEvenWithAllPrerequisitesMet() {
        siege = world(2);
        study(RETURN, 1);
        blocked(QUICK_RETURN);
        assertEquals(1, siege.history().researchPoints());
    }

    @Test
    void paymentRequiresBothPrerequisitesInTheRestoredWorld() {
        study(FORTIFICATION, 1);
        study(LONG_SHOT, 1);
        assertTrue(siege.propose(siege.research().revision(), two.id(), ARROW_FEED, team));
        long vote = siege.research().revision();
        assertTrue(siege.voteResearch(vote, one.id(), true, 1, team));
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        saved.getCompound("research").getList("learned", Tag.TAG_STRING).removeIf(tag -> tag.getAsString().equals(LONG_SHOT.name()));
        siege = SiegeData.load(saved, ZOMBIES).siege();
        assertTrue(siege.voteResearch(vote, two.id(), true, 1, team));
        assertFalse(siege.research().open());
        assertEquals(13, siege.history().researchPoints());
        assertEquals(Set.of(FORTIFICATION), siege.research().learned());
    }
}
