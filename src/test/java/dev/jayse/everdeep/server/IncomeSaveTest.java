package dev.jayse.everdeep.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreRepair;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class IncomeSaveTest {
    private final Cell core = new Cell(0, 70, 0);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final List<Participant> team = List.of(one, two);
    private final List<UUID> arrivals = new ArrayList<>();

    private SiegeData battle(int number) {
        return battle(number, BaseAssets.EMPTY);
    }

    private SiegeData battle(int number, BaseAssets assets) {
        var wave = Wave.announce(number, 2, core, ZOMBIES);
        var view = new Siege.View(core, 500, wave, wave.preparationTicks(), Siege.Stage.PREPARATION, Set.of(),
                Set.of(), 0, Map.of(), WaveRewards.NONE, assets);
        var siege = new Siege(ZOMBIES, view, 7);
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> {
            var id = new UUID(2, arrivals.size());
            arrivals.add(id);
            return id;
        }));
        return new SiegeData(siege);
    }

    private SiegeData reload(SiegeData data) {
        return SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
    }

    @ParameterizedTest
    @CsvSource({"1,REGULAR,2", "5,MINI_BOSS,8", "10,BOSS,16"})
    void firstModelUsesTheLegacyMobRankOnceAndKeepsGrossIncomeAfterRepairAndLoss(
            int wave, Wave.Rank rank, int payment) throws Exception {
        // The 6d25622 JAR wrote these v19 battles with 20 coins and two enemies already deployed.
        CompoundTag old;
        try (var input = getClass().getResourceAsStream("income-v19-wave-" + wave + ".snbt")) {
            assertNotNull(input);
            old = TagParser.parseTag(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
        var restored = reload(SiegeData.load(old, ZOMBIES));
        var enemy = new UUID(2, 0);
        restored.setDirty(false);
        assertFalse(restored.enemyDied(6, enemy, rank, team));
        assertFalse(restored.enemyDied(Siege.NO_BATTLE, enemy, rank, team));
        assertFalse(restored.isDirty());
        assertTrue(restored.enemyDied(7, enemy, rank, team));
        assertTrue(restored.isDirty());
        assertEquals(20 + payment, left.getLast().view().assets().coins());
        assertEquals(left.getLast(), right.getLast());
        repair(restored.siege());
        var after = reload(restored);
        assertFalse(after.enemyDied(7, enemy, rank, team));
        assertEquals(10 + payment, after.siege().view().orElseThrow().assets().coins());
        assertEquals(20 + payment, after.siege().view().orElseThrow().assets().earned());
        assertTrue(after.siege().defenderDied(one.id()));
        assertTrue(after.siege().defenderDied(two.id()));
        assertEquals(Siege.Outcome.DEFEAT, after.siege().finishBattle(team));
        assertEquals(0, left.getLast().view().assets().coins());
        assertEquals(left.getLast(), right.getLast());
        var history = reload(after).siege().history();
        assertEquals(20 + payment, history.lastEarned());
        assertEquals(rank == Wave.Rank.BOSS ? 1 : 0, history.lastBosses());
        assertEquals(0, history.researchPoints());
    }

    private void repair(Siege siege) {
        var token = new UUID(3, 5);
        siege.offerRepair(one, core, token, false).orElseThrow();
        assertEquals(CoreRepair.Result.REPAIRED, siege.repair(one.id(), token, CoreRepair.Payment.COINS, p -> fail(), team));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void firstModelCountsOnlyActualDeathsBeforeSpendingAndDefeatRegardlessOfTickOrder(boolean defenderFirst) {
        var data = battle(5);
        var siege = data.siege();
        for (var enemy : arrivals.subList(1, 6)) assertTrue(siege.enemyDied(enemy, team));
        repair(siege);
        var loaded = reload(data);
        var battle = loaded.siege();
        assertEquals(0, battle.view().orElseThrow().assets().coins());
        assertEquals(10, battle.view().orElseThrow().assets().earned());
        assertTrue(battle.defenderDied(one.id()));
        if (defenderFirst) assertTrue(battle.defenderDied(two.id()));
        assertTrue(battle.enemyDied(arrivals.getFirst(), team));
        if (!defenderFirst) assertTrue(battle.defenderDied(two.id()));
        assertEquals(8, battle.view().orElseThrow().assets().coins());
        assertEquals(18, battle.view().orElseThrow().assets().earned());
        var pending = reload(loaded);
        assertFalse(pending.siege().enemyDied(arrivals.getFirst(), team));
        assertEquals(Siege.Outcome.DEFEAT, pending.finishBattle(7, team, part -> {}, (center, assets) -> {
            assertEquals(8, assets.coins());
            assertFalse(pending.siege().enemyDied(7, arrivals.getLast(), Wave.Rank.REGULAR, team));
        }));
        assertEquals(Siege.Stage.DEFEAT, left.getLast().view().stage());
        assertEquals(0, left.getLast().view().assets().coins());
        assertEquals(left.getLast(), right.getLast());
        var after = reload(pending).siege();
        assertEquals(18, after.history().lastEarned());
        assertEquals(0, after.lastDefeat().orElseThrow().assets().coins());
        assertFalse(after.enemyDied(arrivals.getLast(), team));
        assertEquals(Siege.Outcome.UNDECIDED, after.finishBattle(team));
    }

    @Test
    void bothPlayersSeeTheFinalPaymentDuringTheVoteAndWhileWaitingForTheOtherDefender() throws IOException {
        var data = battle(1);
        var siege = data.siege();
        assertTrue(siege.defenderDied(one.id()));
        for (var enemy : arrivals) assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertEquals(Siege.Stage.RETURNING, left.getLast().view().stage());
        var returning = left.getLast().view();
        assertEquals(returning, right.getLast().view());
        assertTrue(siege.openVote(List.of(two)));
        siege.onJoin(one);
        var reward = right.getLast().view();
        assertEquals(Siege.Stage.REWARD, reward.stage());
        assertEquals(reward, left.getLast().view());
        for (var lang : List.of("ru_ru", "en_us")) {
            JsonObject texts;
            try (var input = getClass().getResourceAsStream("/assets/everdeep/lang/" + lang + ".json")) {
                assertNotNull(input);
                texts = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            }
            for (var view : List.of(returning, reward)) {
                for (var player : team) {
                    var message = SiegeMessages.phase(view, player.id());
                    var status = assertInstanceOf(TranslatableContents.class, message.getContents());
                    var phase = (Component) status.getArgs()[1];
                    var text = assertInstanceOf(TranslatableContents.class, phase.getContents());
                    var rendered = texts.get(text.getKey()).getAsString().formatted(text.getArgs());
                    assertTrue(rendered.contains(Long.toString(view.assets().coins())), text.getKey());
                }
            }
        }
    }

    @Test
    void aRestartAfterVictoryKeepsBothIncomeAndTheChosenBonus() {
        var data = battle(1);
        var siege = data.siege();
        for (var enemy : arrivals) assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        for (var member : team) assertTrue(siege.vote(1, member.id(), WaveRewards.Bonus.CORE, team, n -> fail()));
        var restored = reload(data).siege().view().orElseThrow();
        assertTrue(restored.assets().coins() > 0);
        assertEquals(left.getLast().view().assets().coins(), restored.assets().coins());
        assertEquals(restored.assets().coins(), restored.assets().earned());
        assertEquals(1, restored.rewards().count(WaveRewards.Bonus.CORE));
        assertEquals(left.getLast().view().maxHealth(), restored.maxHealth());
    }

    @Test
    void aFullTreasuryDoesNotBecomeNegativeOrPreventAnEnemyFromDying() {
        var full = new BaseAssets(Long.MAX_VALUE - 1, Set.of(), Map.of(), Map.of(), Long.MAX_VALUE);
        var siege = reload(battle(1, full)).siege();
        assertTrue(siege.enemyDied(arrivals.getFirst(), team));
        assertEquals(Long.MAX_VALUE, left.getLast().view().assets().coins());
        assertEquals(Long.MAX_VALUE, right.getLast().view().assets().earned());
    }

    @ParameterizedTest
    @CsvSource({"5,8", "10,16"})
    void firstModelKeepsOriginalCostAfterRepairAndReloadEvenIfEntityAttributesChange(int wave, int payment) {
        var data = battle(wave);
        var siege = data.siege();
        var boss = arrivals.getFirst();
        assertFalse(siege.enemyDied(6, boss, Wave.Rank.BOSS, team));
        for (var enemy : arrivals.subList(1, 6)) {
            assertTrue(siege.enemyDied(7, enemy, Wave.Rank.BOSS, team));
        }
        assertEquals(10, left.getLast().view().assets().coins());
        repair(siege);
        assertEquals(0, right.getLast().view().assets().coins());
        assertTrue(siege.pauseIfNeeded(List.of()));
        var restored = reload(data).siege();
        assertTrue(restored.paused());
        assertFalse(restored.enemyDied(boss, team));
        restored.onJoin(one);
        restored.onJoin(two);
        assertTrue(restored.resume(one.id(), 7, team));
        assertFalse(restored.enemyDied(arrivals.get(1), team));
        assertTrue(restored.enemyDied(7, boss, Wave.Rank.REGULAR, team));
        assertEquals(payment, left.getLast().view().assets().coins());
        assertEquals(left.getLast(), right.getLast());
    }
}
