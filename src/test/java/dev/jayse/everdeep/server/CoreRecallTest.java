package dev.jayse.everdeep.server;

import com.mojang.brigadier.CommandDispatcher;
import dev.jayse.everdeep.network.ResearchPackets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.PermanentRewards;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Research.Technology.*;
import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.*;
import static org.junit.jupiter.api.Assertions.*;

class CoreRecallTest {
    private final Cell core = new Cell(10, 70, 8);
    private final Cell entrance = new Cell(100, 63, 40);
    private final Cell landing = new Cell(12, 70, 8);
    private final ReturnPoint.Landing safe = new ReturnPoint.Landing(true, 0, true, false);
    private final Participant one = new Participant(new UUID(1, 1), MINING, true, false, n -> {});
    private final Participant two = new Participant(new UUID(1, 2), NETHER, true, false, n -> {});
    private final List<Participant> team = List.of(one, two);
    private final List<ReturnPoint> arrivals = new ArrayList<>();
    private Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 2, core, ZOMBIES)),
            2, new Siege.History(1, 0, 0, 0, Set.of(), 4), Set.of());

    private ReturnPoint.Landing inspect(ReturnPoint point) {
        assertEquals(OVERWORLD, point.dimension());
        return point.feet().equals(landing) ? safe : ReturnPoint.Landing.BLOCKED;
    }

    private long remaining(Participant player) {
        return siege.recall(player).orElseThrow().remaining();
    }

    private void restart() {
        var tag = new SiegeData(siege).save(new CompoundTag(), null);
        siege = SiegeData.load(tag, ZOMBIES).siege();
    }

    @Test
    void firstModelTheSecondTripIsAvailableImmediatelyAndNotReplenishedByLoginOrReload() {
        siege.restoreExpeditions(new Expeditions(new Cell(0, 70, 0), Map.of(one.id(), entrance)));
        assertTrue(siege.recall(one).isEmpty());
        assertTrue(siege.returnToCore(one, 2, 0, p -> fail(), p -> fail()).isEmpty());
        study(siege, team, RETURN);
        assertEquals(1, remaining(one));
        assertEquals(1, remaining(two));
        assertTrue(siege.returnToCore(one, 2, 0, this::inspect, p -> false).isEmpty());
        assertEquals(entrance, siege.expeditions().entrances().get(one.id()));
        assertEquals(1, remaining(one));
        assertEquals(new ReturnPoint(OVERWORLD, landing),
                siege.returnToCore(one, 2, 0, this::inspect, arrivals::add).orElseThrow());
        assertFalse(siege.expeditions().entrances().containsKey(one.id()));
        var home = new Participant(one.id(), OVERWORLD, true, false, n -> {});
        var online = List.of(home, two);
        assertEquals(0, remaining(home));
        assertEquals(1, remaining(two));
        study(siege, online, QUICK_RETURN);
        assertEquals(1, remaining(home));
        assertEquals(2, remaining(two));
        assertTrue(siege.returnToCore(home, 2, 0, p -> fail(), p -> fail()).isEmpty());
        assertFalse(siege.disconnected(home, List.of(two)));
        restart();
        siege.onJoin(home, online);
        assertEquals(1, remaining(home));
        assertTrue(siege.returnToCore(home, 2, 1, this::inspect, arrivals::add).isPresent());
        restart();
        assertEquals(0, remaining(home));
        assertTrue(siege.returnToCore(home, 2, 2, p -> fail(), p -> fail()).isEmpty());
        assertEquals(2, remaining(two));
        assertEquals(2, arrivals.size());
    }

    @Test
    void blockedOccupiedUnloadedAndInterruptedTripsDoNotSpendTheOnlyUse() {
        study(siege, team, RETURN);
        var before = siege.recall(one);
        for (var blocked : List.of(ReturnPoint.Landing.BLOCKED, new ReturnPoint.Landing(true, 0, true, true),
                new ReturnPoint.Landing(true, 0, false, false), new ReturnPoint.Landing(true, 0.5, true, false))) {
            assertTrue(siege.returnToCore(one, 2, 0, p -> blocked, p -> fail()).isEmpty());
            assertEquals(before, siege.recall(one));
        }
        var seen = new ArrayList<Cell>();
        assertTrue(siege.returnToCore(one, 2, 0, point -> {
            if (seen.contains(point.feet())) return ReturnPoint.Landing.BLOCKED;
            seen.add(point.feet());
            return inspect(point);
        }, p -> fail()).isEmpty());
        assertTrue(seen.contains(landing));
        assertEquals(before, siege.recall(one));
        assertThrows(IllegalStateException.class, () -> siege.returnToCore(one, 2, 0, this::inspect, p -> {
            throw new IllegalStateException("interrupted");
        }));
        assertEquals(before, siege.recall(one));
        var target = siege.returnToCore(one, 2, 0, this::inspect, p -> {
            assertTrue(siege.returnToCore(one, 2, 0, q -> fail(), q -> fail()).isEmpty());
            return arrivals.add(p);
        }).orElseThrow();
        assertEquals(List.of(target), arrivals);
        assertEquals(0, remaining(one));
    }

    @Test
    void battleStartDuringTheSearchOrLossOfAccessPreventsMovement() {
        study(siege, team, RETURN);
        for (var blocked : List.of(new Participant(one.id(), MINING, false, false, n -> {}),
                new Participant(one.id(), OVERWORLD, true, true, n -> {}),
                new Participant(one.id(), OVERWORLD, true, false, true, n -> {}, () -> {}))) {
            assertTrue(siege.returnToCore(blocked, 2, 0, p -> fail(), p -> fail()).isEmpty());
        }
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.returnToCore(one, 2, 0, p -> fail(), p -> fail()).isEmpty());
        assertTrue(siege.resume(one.id(), 2, team));
        assertEquals(1, remaining(one));
        assertTrue(siege.returnToCore(one, 2, 0, point -> {
            if (siege.view().orElseThrow().stage() == Siege.Stage.PREPARATION) {
                assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
            }
            return inspect(point);
        }, p -> fail()).isEmpty());
        assertTrue(siege.returnToCore(two, 2, 0, p -> fail(), p -> fail()).isEmpty());
    }

    @Test
    void thePersonalLinkCanBeRequestedAgainAndOnlyASuccessIsSavedBeforeItsReceipt() {
        var chat = new ArrayList<Component>();
        var data = new SiegeData(siege);
        var screen = new SiegeDisplay(c -> {}, chat::add, c -> {}, c -> {});
        var miner = new Participant(one.id(), MINING, true, false, notice ->
                screen.deliver(data, notice, () -> one, () -> {}, () -> {}, () -> {}));
        var pair = List.of(miner, two);
        study(siege, pair, RETURN);
        var button = chat.getLast();
        var click = button.getSiblings().getLast().getStyle().getClickEvent();
        assertEquals(ClickEvent.Action.RUN_COMMAND, click.getAction());
        assertEquals("/everdeep return 2 0", click.getValue());
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        ReadyCommands.register(new RegisterCommandsEvent(dispatcher, null, null));
        for (var command : List.of("everdeep return", click.getValue().substring(1))) {
            var parsed = dispatcher.parse(command, (CommandSourceStack) null);
            assertFalse(parsed.getReader().canRead());
            assertNotNull(parsed.getContext().getCommand());
        }
        chat.clear();
        assertFalse(CoreRecall.execute(siege, miner, Siege.NO_BATTLE, 0, p -> fail(), p -> fail(),
                () -> fail(), chat::add));
        assertEquals(List.of(button), chat);
        chat.clear();
        assertFalse(CoreRecall.execute(siege, miner, 2, 0, this::inspect, p -> false, () -> fail(), chat::add));
        assertEquals(List.of(Component.translatable("everdeep.recall.blocked"), button), chat);
        chat.clear();
        var saves = new ArrayList<CompoundTag>();
        assertTrue(CoreRecall.execute(siege, miner, 2, 0, this::inspect, arrivals::add,
                () -> saves.add(data.save(new CompoundTag(), null)), message -> {
                    assertEquals(1, saves.size());
                    chat.add(message);
                }));
        assertEquals(Component.translatable("everdeep.recall.arrived", landing.x(), landing.y(), landing.z()), chat.getFirst());
        assertEquals(Component.translatable("everdeep.recall.status", core.x(), core.y(), core.z(), 0L), chat.getLast());
        var saved = SiegeData.load(saves.getFirst(), ZOMBIES).siege();
        assertEquals(0, saved.recall(one).orElseThrow().remaining());
        assertEquals(1, saved.recall(two).orElseThrow().remaining());
        study(siege, pair, QUICK_RETURN);
        assertEquals("/everdeep return 2 1", chat.getLast().getSiblings().getLast().getStyle().getClickEvent().getValue());
        chat.clear();
        assertFalse(CoreRecall.execute(siege, miner, 2, 0, p -> fail(), p -> fail(), () -> fail(), chat::add));
        assertEquals(Component.translatable("everdeep.recall.stale"), chat.getFirst());
        assertEquals(1, remaining(one));
    }

    @Test
    void scenario21TwoTravelersReturnToTheNewCoreWithOnlyPermanentProgress() {
        study(siege, team, RETURN);
        study(siege, team, QUICK_RETURN);
        siege.unlockRepairDiscount();
        assertTrue(siege.produced("minecraft:iron_ingot", team));
        assertTrue(siege.returnToCore(one, 2, 0, this::inspect, arrivals::add).isPresent());
        var home = new Participant(one.id(), OVERWORLD, true, false, n -> {});
        var online = List.of(home, two);
        winFirstWave(online);
        assertEquals(2, remaining(home));
        assertTrue(siege.returnToCore(home, 2, 0, p -> fail(), p -> fail()).isEmpty());
        assertTrue(siege.returnToCore(home, 3, 0, this::inspect, arrivals::add).isPresent());
        assertEquals(1100, siege.view().orElseThrow().maxHealth());
        assertTrue(siege.view().orElseThrow().assets().shop().contains("minecraft:iron_ingot"));
        loseSecondWaveAndUnlockTurret(online);
        restart();
        var center = new Cell(110, 70, 8);
        var target = new Siege.Target(center, new Cell(110, 69, 8));
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        }, List.of(home)));
        var guest = new Participant(new UUID(1, 3), END, true, false, n -> {});
        assertTrue(siege.onJoin(guest, List.of(home, guest)));
        var menu = ResearchPackets.Menu.from(siege, guest, false);
        assertEquals(ResearchPackets.Menu.from(siege, home, false), menu);
        assertEquals(List.of("RETURN", "QUICK_RETURN"), menu.learned());
        assertEquals(2, menu.points());
        assertTrue(siege.repairDiscountUnlocked());
        var recipes = new HashSet<ResourceLocation>();
        RecipeAccess.sync(siege, recipes::contains, recipes::addAll, recipes::removeAll);
        assertEquals(Set.of(ResourceLocation.parse("everdeep:crossbow_turret")), recipes);
        var view = siege.view().orElseThrow();
        assertEquals(1, view.wave().number());
        assertEquals(1000, view.maxHealth());
        assertEquals(1000, view.health());
        assertEquals(0, view.assets().coins());
        assertTrue(view.assets().shop().isEmpty());
        assertEquals(WaveRewards.NONE, view.rewards());
        assertTrue(siege.returnToCore(home, 3, 1, p -> fail(), p -> fail()).isEmpty());
        arrivals.clear();
        var spots = List.of(new Cell(112, 70, 8), new Cell(113, 70, 8));
        for (var player : List.of(home, guest)) {
            var chat = new ArrayList<Component>();
            assertEquals(2, remaining(player));
            var expected = spots.get(arrivals.size());
            assertTrue(CoreRecall.execute(siege, player, 4, 0, p -> spots.contains(p.feet()) && !arrivals.contains(p)
                    ? safe : ReturnPoint.Landing.BLOCKED, arrivals::add, () -> {}, chat::add));
            assertEquals(new ReturnPoint(OVERWORLD, expected), arrivals.getLast());
            assertEquals(List.of(Component.translatable("everdeep.recall.arrived", expected.x(), expected.y(), expected.z()),
                    CoreRecall.control(new Siege.Recall(4, center, 1, 2))), chat);
        }
        restart();
        assertEquals(1, remaining(home));
        assertEquals(1, remaining(guest));
    }

    private void winFirstWave(List<Participant> online) {
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), online));
        int[] count = {0};
        assertTrue(siege.deploy(group -> new UUID(9, ++count[0])));
        for (var id : siege.view().orElseThrow().enemies()) assertTrue(siege.enemyDied(id, online));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
        for (var player : online) assertTrue(siege.vote(1, player.id(), WaveRewards.Bonus.CORE, online, n -> fail()));
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(entrance)));
    }

    private void loseSecondWaveAndUnlockTurret(List<Participant> online) {
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), online));
        for (var player : online) assertTrue(siege.defenderDied(player));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(online));
        assertTrue(siege.view().isEmpty());
        assertTrue(siege.returnToCore(one, 4, 0, p -> fail(), p -> fail()).isEmpty());
        for (var player : online) {
            assertTrue(siege.returnAfterDefeat(player.id(), null, core, p -> safe, () -> fail(), p -> true));
        }
        int option = siege.permanent().options().indexOf(PermanentRewards.Reward.CROSSBOW_TURRET);
        for (var player : online) {
            assertTrue(siege.votePermanent(4, 2, 1, player.id(), option, 1, online, n -> fail()));
        }
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(entrance)));
    }
}
