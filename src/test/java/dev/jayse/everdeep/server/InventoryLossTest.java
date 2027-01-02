package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RewardPackets.Choice;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.WaveRewards;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.finishRewards;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryLossTest {
    private static Participant participant(int id) {
        return new Participant(new UUID(10, id), Siege.Dimension.OVERWORLD, true, false, notice -> {});
    }

    private static Participant spectatorOf(Participant player) {
        return new Participant(player.id(), player.dimension(), true, true, n -> {});
    }

    private static Participant deadOf(Participant player) {
        return new Participant(player.id(), player.dimension(), false, false, n -> {});
    }

    private final Participant builder = participant(1);
    private final Participant ally = participant(2);
    private final Participant absent = participant(3);
    private final Participant newcomer = participant(4);
    private final List<Participant> team = List.of(builder, ally);

    private void place(SiegeData data, List<Participant> present) {
        var target = new Siege.Target(new Cell(0, 64, 0), new Cell(0, 63, 0));
        finishRewards(data.siege(), present);
        assertEquals(Siege.Placement.PLACED, data.siege().placeCore(target, Siege.Dimension.OVERWORLD, true, target,
                new Siege.Site() {
                    public boolean freeAndSupported(Cell part) { return true; }
                    public boolean install(List<Cell> parts) { return true; }
                }, present));
    }

    private SiegeData restart(SiegeData data) {
        return SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
    }

    private void start(SiegeData data, List<Participant> present) {
        var siege = data.siege();
        if (siege.expeditions().changing()) {
            assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
        }
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), present));
    }

    private void loseAlone(SiegeData data, Participant defender) {
        assertTrue(data.siege().defenderDied(defender));
        assertEquals(Siege.Outcome.DEFEAT, data.siege().finishBattle(List.of(defender)));
    }

    @Test
    void aLaterLossCancelsTheMissedVictoryButDoesNotRestoreTheOldInventory() {
        var data = new SiegeData(ZOMBIES);
        place(data, team);
        start(data, team);
        var siege = data.siege();
        var player = new CompoundTag();
        assertTrue(siege.defenderDied(ally));
        data.recordObserver(ally.id(), player);
        data.onJoin(newcomer);
        var present = List.of(builder, newcomer);
        win(siege, present);
        assertFalse(restart(data).applyInventoryLoss(ally.id(), player.copy(), () -> fail("victory")));
        assertTrue(siege.view().orElseThrow().revivals().containsKey(ally.id()));
        assertTrue(siege.vote(1, builder.id(), WaveRewards.Bonus.CORE, present, n -> fail()));
        assertFalse(siege.disconnected(newcomer, List.of(builder)));
        var next = restart(data);
        start(next, List.of(builder));
        loseAlone(next, builder);
        var later = restart(next);
        assertTrue(later.applyInventoryLoss(newcomer.id(), new CompoundTag(), () -> {}));
        place(later, List.of(absent));
        start(later, List.of(absent));
        var login = restart(later);
        var inventory = new ArrayList<>(List.of("bag"));
        assertTrue(login.applyInventoryLoss(ally.id(), player, inventory::clear));
        login.restoreCondition(ally.id(), player, () -> 1f, hp -> fail(), () -> {}, () -> fail("already applied"));
        assertFalse(login.siege().revive(ally.id(), new Cell(0, 64, 0), p -> fail(), p -> fail(), p -> fail()));
        assertTrue(login.siege().returnAfterDefeat(ally.id(), null, new Cell(0, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        login.recordReturn(ally.id(), player);
        login.onJoin(ally);
        assertTrue(inventory.isEmpty());
        assertEquals(Siege.Admission.WAITING, login.siege().view().orElseThrow().admission(ally.id()));
        loseAlone(login, absent);
        inventory.add("new pickaxe");
        assertFalse(restart(login).applyInventoryLoss(ally.id(), player.copy(), inventory::clear));
        assertEquals(List.of("new pickaxe"), inventory);
    }

    @Test
    void theLaterOfTwoLossesStillAppliesIfTheFirstWasAlreadyReceived() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder, absent));
        start(data, List.of(builder));
        loseAlone(data, builder);
        var first = new CompoundTag();
        assertTrue(data.applyInventoryLoss(absent.id(), first, () -> {}));
        var next = restart(data);
        place(next, List.of(ally, absent));
        start(next, List.of(ally));
        loseAlone(next, ally);
        for (var player : List.of(first, new CompoundTag())) {
            var inventory = new ArrayList<>(List.of("bag"));
            assertTrue(restart(next).applyInventoryLoss(absent.id(), player, inventory::clear));
            assertTrue(inventory.isEmpty());
            assertFalse(restart(next).applyInventoryLoss(absent.id(), player.copy(), () -> fail("duplicate")));
        }
    }

    @Test
    void aReplayedBattleAfterRejoiningCanLoseNewItemsButACompletedDefeatCannot() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder));
        start(data, List.of(builder));
        var replay = restart(data);
        var player = new CompoundTag();
        assertTrue(data.siege().defenderDied(builder));
        var pending = restart(data);
        assertEquals(Siege.Outcome.DEFEAT, data.siege().finishBattle(List.of(builder)));
        assertTrue(data.applyInventoryLoss(builder.id(), player, () -> {}));
        var inventory = new ArrayList<>(List.of("new sword"));
        assertFalse(pending.applyInventoryLoss(builder.id(), player.copy(), inventory::clear));
        assertEquals(Siege.Outcome.DEFEAT, pending.siege().finishBattle(List.of(builder)));
        assertFalse(pending.applyInventoryLoss(builder.id(), player.copy(), inventory::clear));
        assertFalse(replay.applyInventoryLoss(builder.id(), player, inventory::clear));
        assertEquals(List.of("new sword"), inventory);
        replay.onJoin(builder);
        var later = restart(replay);
        loseAlone(later, builder);
        assertTrue(later.applyInventoryLoss(builder.id(), player, inventory::clear));
        assertTrue(inventory.isEmpty());
    }

    private void destroyCore(Siege siege, List<Participant> remaining) {
        var attacks = new ArrayList<CoreAttack>();
        assertTrue(siege.deploy(group -> {
            var id = new UUID(88, attacks.size());
            attacks.add(new CoreAttack(id, 0, 65, 0, p -> true));
            return id;
        }));
        for (int tick = 0; tick < 100000 && !siege.view().orElseThrow().defeatPending(); tick += CoreAttack.INTERVAL) {
            siege.strikeCore(tick, attacks, remaining);
        }
        assertTrue(siege.view().orElseThrow().defeatPending());
    }

    private SiegeData legacy(String file) throws IOException {
        try (var input = new DataInputStream(getClass().getResourceAsStream("format5/79fdda9/" + file + ".nbt"))) {
            return SiegeData.load(NbtIo.read(input), ZOMBIES);
        }
    }

    @Test
    void aLegacyBattleChargesKnownDefendersOnCoreLossButNotPastDefeatsOrSpectators() throws IOException {
        var spectator = spectatorOf(newcomer);
        var battle = legacy("battle");
        battle.onJoin(spectator);
        var siege = battle.siege();
        assertFalse(siege.disconnected(ally, List.of(builder, spectator)));
        var player = new CompoundTag();
        var inventory = new ArrayList<>(List.of("helmet", "sword", "shield"));
        var online = new Participant(builder.id(), builder.dimension(), true, false, notice -> {
            if (notice.view().stage() == Siege.Stage.DEFEAT) {
                assertTrue(battle.applyInventoryLoss(builder.id(), player, inventory::clear));
            }
        });
        var remaining = List.of(online, spectator);
        destroyCore(siege, remaining);
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(remaining));
        assertTrue(inventory.isEmpty());
        var lost = restart(battle);
        assertTrue(lost.applyInventoryLoss(ally.id(), new CompoundTag(), () -> {}));
        assertFalse(lost.applyInventoryLoss(spectator.id(), new CompoundTag(), () -> fail("spectator")));
        var upgraded = legacy("defeat");
        assertFalse(upgraded.applyInventoryLoss(builder.id(), new CompoundTag(), () -> fail("retroactive loss")));
    }

    @Test
    void logoutDuringPreparationPersistsAdmissionBeforeThePlayerFile() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder));
        var disk = data.save(new CompoundTag(), null);
        data.setDirty(false);
        data.onJoin(absent);
        assertTrue(data.isDirty());
        assertFalse(data.onLogout(absent, List.of(builder), () -> disk.merge(data.save(new CompoundTag(), null))));
        var next = SiegeData.load(disk, ZOMBIES);
        start(next, List.of(builder));
        next.onJoin(newcomer);
        assertFalse(next.onLogout(newcomer, List.of(builder), () -> fail("no admission to save")));
        loseAlone(next, builder);
        var inventory = new ArrayList<>(List.of("bag"));
        assertTrue(restart(next).applyInventoryLoss(absent.id(), new CompoundTag(), inventory::clear));
        assertTrue(inventory.isEmpty());
    }

    @Test
    void enteringPreparationAfterAnOrdinaryRespawnIsEnoughEvenWhenMissingTheBattle() {
        var data = new SiegeData(ZOMBIES);
        var dead = deadOf(ally);
        var spectator = spectatorOf(newcomer);
        place(data, List.of(builder, dead, spectator));
        assertFalse(data.siege().respawn(ally, team));
        assertFalse(data.applyInventoryLoss(ally.id(), new CompoundTag(), () -> fail("ordinary death")));
        var next = restart(data);
        start(next, List.of(builder));
        loseAlone(next, builder);
        assertTrue(next.applyInventoryLoss(ally.id(), new CompoundTag(), () -> {}));
        assertFalse(next.applyInventoryLoss(spectator.id(), new CompoundTag(), () -> fail("spectator")));
    }

    @Test
    void aDestroyedCoreClearsTheInventoryBeforeTheFirstSyncEvenWhileChunksAreLoading() {
        var data = new SiegeData(ZOMBIES);
        place(data, team);
        start(data, team);
        var siege = data.siege();
        destroyCore(siege, team);
        var loading = restart(data);
        assertTrue(loading.siege().view().orElseThrow().defeatPending());
        var dropped = new ItemTossEvent(null, null);
        ObserverItems.retainOverflow(dropped, data, builder.id(), new CompoundTag(),
                () -> MiningRecoveryTest.inventory("diamond", 1).getCompound(0));
        assertTrue(dropped.isCanceled(), "workbench inputs cannot escape pending defeat");
        var other = new ItemTossEvent(null, null);
        ObserverItems.retainOverflow(other, data, newcomer.id(), new CompoundTag(), () -> fail("not a participant"));
        assertFalse(other.isCanceled());
        var player = new CompoundTag();
        var inventory = new ArrayList<>(List.of("diamonds"));
        MiningWorlds.redirect(new CompoundTag(), loading, builder.id(), player, inventory::clear);
        assertTrue(inventory.isEmpty());
        assertTrue(loading.siege().watchOnly(builder.id()));
        assertFalse(loading.applyInventoryLoss(newcomer.id(), new CompoundTag(), () -> fail("no admission")));
        var finished = restart(loading);
        assertEquals(Siege.Outcome.DEFEAT, finished.siege().finishBattle(team));
        assertFalse(finished.applyInventoryLoss(builder.id(), player.copy(), () -> fail("duplicate")));
        assertTrue(finished.applyInventoryLoss(ally.id(), new CompoundTag(), () -> {}));
    }

    private List<String> inventoryOnLogin(SiegeData data, CompoundTag player) {
        var inventory = new ArrayList<>(List.of("diamond"));
        MiningWorlds.redirect(new CompoundTag(), restart(data), ally.id(), player, inventory::clear);
        return inventory;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aMinerIsOnlyAdmittedOnceTheReturnFromAnOldMineSucceeds(boolean loaded) {
        var data = new SiegeData(ZOMBIES);
        var solo = List.of(builder);
        var gate = new Cell(80, 68, 0);
        var player = new CompoundTag();
        MiningWorlds.entered(player, 0, gate);
        place(data, solo);
        start(data, solo);
        var siege = data.siege();
        win(siege, solo);
        assertTrue(siege.vote(1, builder.id(), WaveRewards.Bonus.CORE, solo, n -> fail()));
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
        assertTrue(data.onLogout(builder, List.of(), () -> {}));
        var login = new CompoundTag();
        login.putString("Dimension", "everdeep:mining");
        var spawn = MiningWorlds.redirect(login, data, ally.id(), player, () -> fail("no loss yet"));
        assertEquals("minecraft:overworld", spawn.getString("Dimension"));
        assertTrue(MiningWorlds.awaitingReturn(player));
        var landings = new ArrayList<ReturnPoint>();
        var notices = new ArrayList<Participant.Notice>();
        var miner = Participant.online(ally.id(), ally.dimension(), true, false, false, MiningWorlds.awaitingReturn(player),
                () -> MiningWorlds.returnMiner(player, data,
                        () -> siege.leaveMine(ally.id(), gate, p -> new ReturnPoint.Landing(true, 0, loaded, false),
                                p -> fail(), landings::add),
                        () -> Participant.online(ally.id(), ally.dimension(), true, false, false,
                                MiningWorlds.awaitingReturn(player), () -> {}, notices::add)), n -> {});
        data.onJoin(miner);
        data.onJoin(builder);
        assertTrue(siege.resume(builder.id(), siege.battleId(), List.of(builder, miner)));
        assertEquals(loaded ? 1 : 0, landings.size());
        assertEquals(!loaded, MiningWorlds.awaitingReturn(player));
        assertEquals(loaded ? 1 : 0, notices.size());
        if (loaded) {
            assertEquals(Participant.Event.ACCESS, notices.getFirst().event());
            assertEquals(Siege.Stage.PREPARATION, notices.getFirst().view().stage());
            var dead = deadOf(ally);
            assertFalse(siege.defenderDied(dead));
            data.onLogout(dead, solo, () -> {});
        } else {
            var online = List.of(builder, miner);
            data.waitingMode.changed(miner, player.getCompound(Player.PERSISTED_NBT_TAG));
            assertFalse(siege.advance(1, online));
            assertFalse(siege.ready(ally.id(), siege.battleId(), true, online));
            assertFalse(siege.openStorage(miner, siege.view().orElseThrow().center(), new UUID(33, 99)));
            data.onLogout(miner, solo, () -> {});
        }
        start(data, solo);
        loseAlone(data, builder);
        assertEquals(loaded ? List.of() : List.of("diamond"), inventoryOnLogin(data, player));
    }

    private final class ReturningMiner {
        private final SiegeData data;
        private final CompoundTag saved = new CompoundTag();
        private final CompoundTag persisted = new CompoundTag();
        private final List<GameType> modes = new ArrayList<>(List.of(GameType.SURVIVAL));
        private final List<Component> chat = new ArrayList<>();
        private final List<Component> bar = new ArrayList<>();
        private final List<Choice> choices = new ArrayList<>();
        private final SiegeDisplay display = new SiegeDisplay(bar::add, chat::add, choices::add, alert -> fail());
        private final Cell gate = new Cell(80, 68, 0);
        private boolean loaded;
        private boolean cancelRestore;

        ReturningMiner(SiegeData data) {
            this(data, false);
        }

        ReturningMiner(SiegeData data, boolean afterDefeat) {
            this.data = data;
            MiningWorlds.entered(saved, 0, gate);
            var login = new CompoundTag();
            login.putString("Dimension", "everdeep:mining");
            var spawn = MiningWorlds.redirect(login, data, ally.id(), saved, () -> assertTrue(afterDefeat));
            assertEquals("minecraft:overworld", spawn.getString("Dimension"));
            assertEquals(!afterDefeat, MiningWorlds.awaitingReturn(saved));
            syncMode();
            data.onJoin(member());
        }

        Participant member() {
            return Participant.online(ally.id(), ally.dimension(), true, false, modes.getLast() == GameType.SPECTATOR,
                    MiningWorlds.awaitingReturn(saved), this::attempt, this::receive);
        }

        private void receive(Participant.Notice notice) {
            display.deliver(data, notice, this::member, this::syncMode, () -> {}, () -> {});
        }

        void syncMode() {
            data.waitingMode.apply(ally.id(), persisted, modes.getLast(),
                    mode -> (!cancelRestore || mode == GameType.SPECTATOR) && changeMode(mode));
        }

        boolean changeMode(GameType mode) {
            modes.add(mode);
            data.waitingMode.changed(member(), persisted);
            return true;
        }

        void attempt() {
            if (!MiningWorlds.awaitingReturn(saved)) return;
            MiningWorlds.returnMiner(saved, data, () -> data.siege().leaveMine(ally.id(), gate,
                    p -> new ReturnPoint.Landing(true, 0, loaded, false), p -> fail(), p -> true), this::member);
        }

        void arrive() {
            loaded = true;
            attempt();
            assertFalse(MiningWorlds.awaitingReturn(saved));
        }
    }

    private ReturningMiner waitingInBattle(SiegeData data) {
        var solo = List.of(builder);
        place(data, solo);
        start(data, solo);
        var miner = new ReturningMiner(data);
        miner.arrive();
        assertEquals(GameType.SPECTATOR, miner.modes.getLast());
        miner.cancelRestore = true;
        return miner;
    }

    private void checkImmediateLoss(ReturningMiner miner) {
        var data = miner.data;
        var siege = data.siege();
        var solo = List.of(builder);
        assertEquals(GameType.SURVIVAL, miner.modes.getLast());
        assertTrue(siege.canReady(miner.member()));
        var ready = ReadyCommands.controls(siege.battleId());
        assertEquals(1, miner.chat.stream().filter(ready::equals).count());
        var dead = deadOf(ally);
        assertFalse(siege.defenderDied(dead));
        data.onLogout(dead, solo, () -> {});
        start(data, solo);
        loseAlone(data, builder);
        assertEquals(List.of(), inventoryOnLogin(data, miner.saved));
    }

    @Test
    void restoringDuringTheVoteResultAdmitsWithoutChangingTheAnnouncedWave() {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var miner = waitingInBattle(data);
        var online = List.of(builder, miner.member());
        win(siege, online);
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
        assertEquals(GameType.SPECTATOR, miner.modes.getLast());
        miner.cancelRestore = false;
        assertTrue(siege.vote(1, builder.id(), WaveRewards.Bonus.CORE, online, n -> fail()));
        var view = siege.view().orElseThrow();
        assertEquals(1, view.wave().participants());
        assertEquals(1, miner.chat.stream().filter(SiegeMessages.result(view)::equals).count());
        checkImmediateLoss(miner);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void restoringDuringJoinOrResumeAdmitsBeforeTheNextTick(boolean paused) {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var solo = List.of(builder);
        var miner = waitingInBattle(data);
        data.onLogout(miner.member(), solo, () -> {});
        win(siege, solo);
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
        assertTrue(siege.vote(1, builder.id(), WaveRewards.Bonus.CORE, solo, n -> fail()));
        if (paused) assertTrue(data.onLogout(builder, List.of(), () -> {}));
        miner.syncMode();
        assertEquals(GameType.SPECTATOR, miner.modes.getLast());
        miner.cancelRestore = paused;
        data.onJoin(miner.member());
        if (paused) {
            assertEquals(GameType.SPECTATOR, miner.modes.getLast());
            data.onJoin(builder);
            miner.cancelRestore = false;
            assertTrue(siege.resume(builder.id(), siege.battleId(), List.of(builder, miner.member())));
        }
        checkImmediateLoss(miner);
    }

    @Test
    void restoringAtCorePlacementAdmitsOnlyToTheNewSiege() {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var miner = waitingInBattle(data);
        var online = List.of(builder, miner.member());
        assertTrue(siege.defenderDied(builder));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(online));
        assertEquals(List.of("diamond"), inventoryOnLogin(data, miner.saved.copy()));
        assertTrue(siege.returnAfterDefeat(builder.id(), null, new Cell(110, 63, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
        assertEquals(GameType.SPECTATOR, miner.modes.getLast());
        miner.cancelRestore = false;
        place(data, online);
        assertEquals(1, siege.view().orElseThrow().wave().participants());
        checkImmediateLoss(miner);
    }

    @Test
    void aMinerStillLoadingAtBattleStartWaitsInSpectatorModeUntilTheOutcome() {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        place(data, List.of(builder));
        var miner = new ReturningMiner(data);
        assertTrue(siege.ready(builder.id(), siege.battleId(), true, List.of(builder, miner.member())));
        var battle = siege.view().orElseThrow();
        assertEquals(Siege.Admission.WAITING, battle.admission(ally.id()));
        var waiting = SiegeMessages.phase(battle, ally.id()).copy().append(" · ").append(Component.translatable("everdeep.gate.loading"));
        assertTrue(miner.chat.contains(waiting));
        assertTrue(miner.bar.getLast().getSiblings().contains(waiting));
        miner.arrive();
        assertEquals(SiegeMessages.phase(battle, ally.id()), miner.chat.getLast());
        assertEquals(SiegeMessages.banner(battle, ally.id()), miner.bar.getLast());
        assertEquals(List.of(GameType.SURVIVAL, GameType.SPECTATOR), miner.modes);
        assertTrue(siege.defenderDied(builder));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of(builder, miner.member())));
        assertEquals(List.of(GameType.SURVIVAL, GameType.SPECTATOR, GameType.SURVIVAL), miner.modes);
        assertEquals(List.of("diamond"), inventoryOnLogin(data, miner.saved));
    }

    @Test
    void aReturningDefenderReceivesTheResultAndClosesVotingEvenBeforeLanding() {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        place(data, team);
        start(data, team);
        win(siege, team);
        data.onLogout(ally, List.of(builder), () -> {});
        var miner = new ReturningMiner(data);
        assertFalse(miner.choices.getFirst().options().isEmpty());
        var online = List.of(builder, miner.member());
        assertTrue(siege.vote(1, builder.id(), WaveRewards.Bonus.CORE, online, n -> fail()));
        assertTrue(siege.vote(1, ally.id(), WaveRewards.Bonus.CORE, online, n -> fail()));
        var preparation = siege.view().orElseThrow();
        var result = SiegeMessages.result(preparation);
        assertEquals(Choice.closed(siege.battleId(), 1), miner.choices.getLast());
        assertTrue(miner.chat.contains(result));
        assertTrue(miner.chat.contains(SiegeMessages.loading(preparation)));
        assertTrue(miner.bar.getLast().getSiblings().contains(result));
        miner.arrive();
        assertEquals(1, miner.chat.stream().filter(result::equals).count());
        assertEquals(1, miner.bar.stream().filter(message -> message.getSiblings().contains(result)).count());
        assertEquals(1, miner.choices.stream().filter(choice -> choice.options().isEmpty()).count());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aLateReturnAfterThePreviousDefeatDoesNotRepeatTheNewVoteOrReadyCommand(boolean cancelFirstRestore) {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var solo = List.of(builder);
        var spawn = new Cell(110, 63, 0);
        place(data, team);
        start(data, team);
        destroyCore(siege, team);
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        assertTrue(siege.returnAfterDefeat(builder.id(), null, spawn,
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        place(data, solo);
        start(data, solo);
        win(siege, solo);
        var miner = new ReturningMiner(data, true);
        assertTrue(siege.vote(1, builder.id(), WaveRewards.Bonus.CORE, List.of(builder, miner.member()), n -> fail()));
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(spawn)));
        var result = SiegeMessages.result(siege.view().orElseThrow());
        assertTrue(siege.returnAfterDefeat(ally.id(), null, spawn,
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        data.recordReturn(ally.id(), miner.saved);
        if (cancelFirstRestore) {
            DefeatReturn.arrived(data, () -> data.waitingMode.apply(ally.id(), miner.persisted,
                    miner.modes.getLast(), mode -> false), miner::member, () -> List.of(builder, miner.member()));
            assertFalse(siege.canReady(miner.member()));
            miner.changeMode(GameType.SURVIVAL);
        } else {
            DefeatReturn.arrived(data, miner::syncMode, miner::member, () -> List.of(builder, miner.member()));
        }
        assertTrue(siege.canReady(miner.member()));
        var ready = ReadyCommands.controls(siege.battleId());
        var dead = deadOf(ally);
        assertFalse(siege.defenderDied(dead));
        data.onLogout(dead, solo, () -> {});
        start(data, solo);
        loseAlone(data, builder);
        assertAll(
                () -> assertEquals(1, miner.chat.stream().filter(result::equals).count()),
                () -> assertEquals(1, miner.bar.stream().filter(message -> message.getSiblings().contains(result)).count()),
                () -> assertEquals(1, miner.choices.stream().filter(choice -> choice.options().isEmpty()).count()),
                () -> assertEquals(1, miner.chat.stream().filter(ready::equals).count()),
                () -> assertEquals(List.of(), inventoryOnLogin(data, miner.saved)));
    }

    @Test
    void pausedAccessFollowsTheNewModeWithoutGrantingParticipation() {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var solo = List.of(builder);
        place(data, solo);
        assertTrue(data.onLogout(builder, List.of(), () -> {}));
        var miner = new ReturningMiner(data);
        var status = SiegeMessages.loading(siege.view().orElseThrow());
        miner.changeMode(GameType.SPECTATOR);
        assertFalse(siege.canResume(miner.member()));
        assertEquals(SiegePause.control(siege, miner.member()), miner.chat.getLast());
        assertEquals(SiegePause.overlay(status, siege, miner.member()), miner.bar.getLast());
        miner.changeMode(GameType.SURVIVAL);
        assertTrue(siege.canResume(miner.member()));
        assertEquals(SiegePause.control(siege.battleId()), miner.chat.getLast());
        assertEquals(SiegePause.overlay(status, siege.battleId()), miner.bar.getLast());
        data.onLogout(miner.member(), List.of(), () -> {});
        assertTrue(siege.resume(builder.id(), siege.battleId(), solo));
        start(data, solo);
        loseAlone(data, builder);
        assertEquals(List.of("diamond"), inventoryOnLogin(data, miner.saved));
    }

    @Test
    void votingAndTheReasonMovementIsBlockedAreVisibleTogetherUntilLanding() {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        place(data, team);
        start(data, team);
        win(siege, team);
        data.onLogout(ally, List.of(builder), () -> {});
        var miner = new ReturningMiner(data);
        var vote = siege.view().orElseThrow();
        var status = SiegeMessages.phase(vote, ally.id()).copy().append(" · ").append(Component.translatable("everdeep.gate.loading"));
        assertTrue(miner.chat.contains(status));
        assertTrue(miner.bar.getLast().getSiblings().contains(status));
        assertTrue(miner.choices.getFirst().open());
        miner.arrive();
        assertEquals(SiegeMessages.phase(vote, ally.id()), miner.chat.getLast());
        assertEquals(1, miner.choices.size());
    }

    @Test
    void aMinerCanSeeTheLoadingNoticeInBothChannelsAndReadyOnArrival() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder));
        var view = data.siege().view().orElseThrow();
        var miner = new ReturningMiner(data);
        var ready = ReadyCommands.controls(data.siege().battleId());
        assertTrue(miner.chat.contains(SiegeMessages.loading(view)));
        assertTrue(miner.bar.getLast().getSiblings().contains(SiegeMessages.loading(view)));
        assertFalse(miner.chat.contains(ready));
        miner.arrive();
        assertTrue(miner.chat.contains(SiegeMessages.phase(view, ally.id())));
        assertTrue(miner.chat.contains(ready));
        assertEquals(SiegeMessages.banner(view, ally.id()), miner.bar.getLast());
    }

    @Test
    void arrivingAtZeroDoesNotOfferPreparationBeforeBattle() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder));
        var siege = data.siege();
        assertFalse(siege.advance(siege.view().orElseThrow().ticksLeft(), List.of(deadOf(builder))));
        var miner = new ReturningMiner(data);
        miner.arrive();
        var view = siege.view().orElseThrow();
        var closed = Component.translatable("everdeep.siege.personal", Component.translatable("everdeep.admission.closed"),
                ((TranslatableContents) SiegeMessages.phase(view, ally.id()).getContents()).getArgs()[1]);
        assertEquals(closed, miner.chat.getLast());
        assertTrue(miner.bar.getLast().getSiblings().contains(closed));
        assertFalse(miner.chat.contains(SiegeMessages.phase(view, ally.id())));
        assertFalse(miner.chat.contains(ReadyCommands.controls(siege.battleId())));
    }

    @Test
    void changingToSpectatorWhileWaitingDoesNotOfferPreparationOnArrival() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder));
        var miner = new ReturningMiner(data);
        miner.changeMode(GameType.SPECTATOR);
        miner.arrive();
        var view = data.siege().view().orElseThrow();
        var watching = Component.translatable("everdeep.siege.personal", Component.translatable("everdeep.admission.spectator"),
                ((TranslatableContents) SiegeMessages.phase(view, ally.id()).getContents()).getArgs()[1]);
        assertEquals(watching, miner.chat.getLast());
        assertTrue(miner.bar.getLast().getSiblings().contains(watching));
        assertFalse(miner.chat.contains(SiegeMessages.phase(view, ally.id())));
        assertFalse(miner.chat.contains(ReadyCommands.controls(data.siege().battleId())));
        assertFalse(data.siege().ready(ally.id(), data.siege().battleId(), true, List.of(builder, miner.member())));
        miner.changeMode(GameType.SURVIVAL);
        assertTrue(miner.chat.contains(SiegeMessages.phase(view, ally.id())));
        assertTrue(miner.chat.contains(ReadyCommands.controls(data.siege().battleId())));
        assertTrue(data.siege().ready(ally.id(), data.siege().battleId(), true, List.of(builder, miner.member())));
    }

    @Test
    void aMinerWaitingForAccessDoesNotIncreaseTheAnnouncedTeam() {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var miner = Participant.online(ally.id(), ally.dimension(), true, false, false, true, () -> {}, n -> {});
        var online = List.of(builder, miner);
        place(data, online);
        assertEquals(1, siege.view().orElseThrow().wave().participants());
        assertTrue(siege.ready(builder.id(), siege.battleId(), true, online));
        win(siege, online);
        assertTrue(siege.vote(1, builder.id(), WaveRewards.Bonus.CORE, online, n -> fail()));
        assertEquals(1, siege.view().orElseThrow().wave().participants());
    }

    @Test
    void preparingPlayersSeeTheLoadingNoticeUntilArrival() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder));
        var view = data.siege().view().orElseThrow();
        var waiting = SiegeMessages.phase(data.siege(), view, new ReturningMiner(data).member());
        var parts = assertInstanceOf(TranslatableContents.class, waiting.getContents()).getArgs();
        assertEquals("everdeep.gate.loading", assertInstanceOf(TranslatableContents.class,
                ((Component) parts[0]).getContents()).getKey());
        assertEquals("everdeep.siege.preparation", assertInstanceOf(TranslatableContents.class,
                ((Component) parts[1]).getContents()).getKey());
        assertEquals(SiegeMessages.phase(view, builder.id()), SiegeMessages.phase(data.siege(), view, builder));
    }

    @Test
    void aPlayerWhoOnlyVisitsDuringAPauseDoesNotLoseItems() {
        var data = new SiegeData(ZOMBIES);
        var solo = List.of(builder);
        place(data, solo);
        assertTrue(data.onLogout(builder, List.of(), () -> {}));
        data.onJoin(ally);
        data.onLogout(ally, List.of(), () -> {});
        data.onJoin(builder);
        assertTrue(data.siege().resume(builder.id(), data.siege().battleId(), solo));
        start(data, solo);
        loseAlone(data, builder);
        assertEquals(List.of("diamond"), inventoryOnLogin(data, new CompoundTag()));
    }

    @Test
    void switchingBackAndForthAtZeroWhileWaitingForRespawnDoesNotGrantAdmission() {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var spectator = spectatorOf(ally);
        var dead = deadOf(builder);
        place(data, List.of(builder, spectator));
        assertFalse(siege.defenderDied(dead));
        assertFalse(siege.advance(siege.view().orElseThrow().ticksLeft(), List.of(dead, spectator)));
        assertEquals(0, siege.view().orElseThrow().ticksLeft());
        data.waitingMode.changed(ally, new CompoundTag());
        data.waitingMode.changed(spectator, new CompoundTag());
        data.onLogout(spectator, List.of(dead), () -> {});
        assertTrue(siege.respawn(builder, List.of(builder)));
        loseAlone(data, builder);
        assertEquals(List.of("diamond"), inventoryOnLogin(data, new CompoundTag()));
    }

    @Test
    void leavingSpectatorModeAndDyingBeforeTheNextTickStillCountsAsPreparation() {
        var data = new SiegeData(ZOMBIES);
        var solo = List.of(builder);
        var spectator = spectatorOf(ally);
        var dead = deadOf(ally);
        place(data, List.of(builder, spectator));
        data.waitingMode.changed(ally, new CompoundTag());
        assertFalse(data.siege().defenderDied(dead));
        data.onLogout(dead, solo, () -> {});
        var next = restart(data);
        start(next, solo);
        loseAlone(next, builder);
        assertEquals(List.of(), inventoryOnLogin(next, new CompoundTag()));
    }

    private enum Preparation { TIME, STORAGE, RESUME, REPAIR, CHANGE_MODE }

    @ParameterizedTest
    @EnumSource(Preparation.class)
    void preparingWhileTheMineChangesCountsEvenIfThePlayerLeavesInSpectatorMode(Preparation action) {
        var data = new SiegeData(ZOMBIES);
        var solo = List.of(builder);
        place(data, solo);
        start(data, solo);
        var siege = data.siege();
        win(siege, solo);
        assertTrue(siege.vote(1, builder.id(), WaveRewards.Bonus.CORE, solo, n -> fail()));
        assertTrue(siege.expeditions().changing());
        var spectator = spectatorOf(ally);
        data.onJoin(spectator);
        var inventory = new ArrayList<>(List.of("sword"));
        if (action == Preparation.TIME) {
            assertFalse(siege.advance(10, team));
        } else if (action == Preparation.RESUME) {
            assertTrue(siege.disconnected(builder, List.of(spectator)));
            data.onJoin(builder);
            assertTrue(siege.resume(ally.id(), siege.battleId(), team));
        } else if (action == Preparation.REPAIR) {
            assertTrue(siege.offerRepair(ally, siege.view().orElseThrow().center(), new UUID(33, 99), false).isPresent());
        } else if (action == Preparation.CHANGE_MODE) {
            data.waitingMode.changed(ally, new CompoundTag());
            data.waitingMode.changed(spectator, new CompoundTag());
        } else {
            var token = new UUID(33, 99);
            assertTrue(siege.deliver("minecraft:diamond", 1, team));
            assertTrue(siege.openStorage(ally, siege.view().orElseThrow().center(), token));
            assertEquals(1, siege.withdraw(ally.id(), token, 0, "minecraft:diamond", n -> {
                inventory.add("diamond");
                return n;
            }, team));
            siege.closeStorage(ally.id());
        }
        data.onLogout(spectator, solo, () -> {});
        start(data, solo);
        loseAlone(data, builder);
        MiningWorlds.redirect(new CompoundTag(), restart(data), ally.id(), new CompoundTag(), inventory::clear);
        assertTrue(inventory.isEmpty());
    }

    @Test
    void aSpectatorWhoReadiesInSurvivalIsAdmittedEvenIfTheyLeaveBeforeTheWave() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder));
        data.onJoin(spectatorOf(ally));
        assertTrue(data.siege().ready(ally.id(), data.siege().battleId(), true, team));
        assertFalse(data.siege().disconnected(ally, List.of(builder)));
        var solo = restart(data);
        start(solo, List.of(builder));
        loseAlone(solo, builder);
        assertTrue(solo.applyInventoryLoss(ally.id(), new CompoundTag(), () -> {}));
    }

    @Test
    void aFallSavedOnlyWithThePlayerAlsoCountsWhenTheLossWasAlreadyFinalized() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder));
        var older = restart(data);
        data.onJoin(ally);
        start(data, team);
        var player = new CompoundTag();
        assertTrue(data.siege().defenderDied(ally));
        data.recordObserver(ally.id(), player);
        start(older, List.of(builder));
        loseAlone(older, builder);
        var later = restart(older);
        var items = new ArrayList<>(List.of("old sword"));
        MiningWorlds.redirect(new CompoundTag(), later, ally.id(), player, items::clear);
        assertTrue(items.isEmpty());
        later.restoreCondition(ally.id(), player, () -> 1f, hp -> {}, () -> {}, () -> fail("duplicate"));
        items.add("new sword");
        MiningWorlds.redirect(new CompoundTag(), restart(later), ally.id(), player.copy(), items::clear);
        assertEquals(List.of("new sword"), items);
    }

    private SiegeData pausedAfterBuilderFell(SiegeData data, CompoundTag paid) {
        assertTrue(data.siege().defenderDied(builder));
        data.recordObserver(builder.id(), paid);
        var replay = restart(data);
        assertTrue(replay.siege().pauseIfNeeded(List.of()));
        return replay;
    }

    @Test
    void restartingOnPauseKeepsTheReceiptOfTheObserverWhoLeftBeforeResume() {
        var data = new SiegeData(ZOMBIES);
        place(data, team);
        start(data, team);
        var paid = new CompoundTag();
        var replay = pausedAfterBuilderFell(data, paid);
        assertTrue(data.siege().defenderDied(ally));
        assertEquals(Siege.Outcome.DEFEAT, data.siege().finishBattle(team));
        data.restoreCondition(builder.id(), paid, () -> 1f, hp -> {}, () -> {}, () -> {});
        assertTrue(data.siege().returnAfterDefeat(builder.id(), null, new Cell(0, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        data.recordReturn(builder.id(), paid);
        var inventory = new ArrayList<>(List.of("new sword"));
        MiningWorlds.redirect(new CompoundTag(), replay, builder.id(), paid, inventory::clear);
        replay.restoreCondition(builder.id(), paid, () -> 1f, hp -> {}, () -> {}, inventory::clear);
        replay.onJoin(builder);
        assertEquals(List.of("new sword"), inventory);
        var disk = new CompoundTag();
        replay.onLogout(builder, List.of(), () -> replay.save(disk, null));
        var after = SiegeData.load(disk, ZOMBIES);
        after.onJoin(ally);
        assertTrue(after.siege().resume(ally.id(), after.siege().battleId(), List.of(ally)));
        loseAlone(after, ally);
        MiningWorlds.redirect(new CompoundTag(), restart(after), builder.id(), paid, inventory::clear);
        assertTrue(inventory.isEmpty());
    }

    @Test
    void anActualResumeAfterAnOlderCheckpointCanStillChargeForTheReplayedSiege() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder));
        start(data, List.of(builder));
        var replay = restart(data);
        assertTrue(replay.siege().pauseIfNeeded(List.of()));
        var player = new CompoundTag();
        loseAlone(data, builder);
        assertTrue(data.applyInventoryLoss(builder.id(), player, () -> {}));
        MiningWorlds.redirect(new CompoundTag(), replay, builder.id(), player, () -> fail("paused"));
        replay.onJoin(builder);
        assertTrue(replay.siege().resume(builder.id(), replay.siege().battleId(), List.of(builder)));
        var later = restart(replay);
        loseAlone(later, builder);
        var items = new ArrayList<>(List.of("sword"));
        MiningWorlds.redirect(new CompoundTag(), later, builder.id(), player, items::clear);
        assertTrue(items.isEmpty());
    }

    @Test
    void aFallSavedOnlyWithThePlayerCountsAsParticipationWhenTheTeamStartsWithoutThem() {
        var data = new SiegeData(ZOMBIES);
        place(data, List.of(builder));
        var older = restart(data);
        data.onJoin(ally);
        start(data, team);
        var player = new CompoundTag();
        assertTrue(data.siege().defenderDied(ally));
        data.recordObserver(ally.id(), player);
        start(older, List.of(builder));
        older.restoreCondition(ally.id(), player, () -> 1f, hp -> {}, () -> {}, () -> fail("no loss yet"));
        var pending = older.siege().view().orElseThrow().revivals().get(ally.id());
        assertNotNull(pending);
        assertTrue(older.siege().revive(ally.id(), new Cell(0, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), p -> fail(), p -> true));
        older.recordRevival(ally.id(), pending, player);
        var later = restart(older);
        loseAlone(later, builder);
        assertTrue(later.applyInventoryLoss(ally.id(), player, () -> {}));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void twoPlayerFilesCanFinishAPausedLossInEitherOrderWithoutWipingNewItems(boolean paidFirst) {
        var data = new SiegeData(ZOMBIES);
        place(data, team);
        start(data, team);
        var paid = new CompoundTag();
        var unpaid = new CompoundTag();
        var replay = pausedAfterBuilderFell(data, paid);
        assertTrue(data.siege().defenderDied(ally));
        data.recordObserver(ally.id(), unpaid);
        assertEquals(Siege.Outcome.DEFEAT, data.siege().finishBattle(team));
        assertTrue(data.applyInventoryLoss(builder.id(), paid, () -> {}));
        data.restoreCondition(builder.id(), paid, () -> 1f, hp -> {}, () -> {}, () -> fail("already applied"));
        var inventory = new ArrayList<>(List.of("new sword"));
        var otherInventory = new ArrayList<>(List.of("old sword"));
        for (var member : paidFirst ? team : List.of(ally, builder)) {
            var player = member == builder ? paid : unpaid;
            var items = member == builder ? inventory : otherInventory;
            MiningWorlds.redirect(new CompoundTag(), replay, member.id(), player, items::clear);
            replay.restoreCondition(member.id(), player, () -> 1f, hp -> {}, () -> {}, items::clear);
            replay.onJoin(member);
        }
        assertTrue(replay.siege().view().orElseThrow().defeatPending());
        assertEquals(Siege.Outcome.DEFEAT, replay.siege().finishBattle(team));
        replay.applyInventoryLoss(builder.id(), paid, inventory::clear);
        assertEquals(List.of("new sword"), inventory);
        assertTrue(otherInventory.isEmpty());
        assertFalse(replay.applyInventoryLoss(ally.id(), unpaid, () -> fail("duplicate")));
    }

    private void win(Siege siege, List<Participant> present) {
        var enemies = new ArrayList<UUID>();
        assertTrue(siege.deploy(group -> {
            enemies.add(new UUID(44, enemies.size()));
            return enemies.getLast();
        }));
        for (var enemy : enemies) assertTrue(siege.enemyDied(enemy, present));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(present));
    }

    @Test
    void aLivingDefenderCanStillDropItems() {
        var data = new SiegeData(ZOMBIES);
        place(data, team);
        start(data, team);
        var drop = new ItemTossEvent(null, null);
        ObserverItems.retainOverflow(drop, data, builder.id(), new CompoundTag(), () -> fail("ordinary drop"));
        assertFalse(drop.isCanceled());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void closingCraftingWithFullInventoryCannotLeaveItemsOutsideTheBase(boolean victory) {
        var data = new SiegeData(ZOMBIES);
        var present = victory ? team : List.of(builder);
        place(data, present);
        start(data, present);
        var siege = data.siege();
        var player = new CompoundTag();
        assertTrue(siege.defenderDied(builder));
        data.recordObserver(builder.id(), player);
        var cursor = MiningRecoveryTest.inventory("iron_axe", 1).getCompound(0);
        var input = MiningRecoveryTest.inventory("diamond", 3).getCompound(0);
        ObserverItems.hold(player.getCompound(Player.PERSISTED_NBT_TAG), cursor);
        // When no inventory slot is free, closing the grid raises ItemTossEvent for the input.
        var drop = new ItemTossEvent(null, null);
        ObserverItems.retainOverflow(drop, data, builder.id(), player, input::copy);
        assertTrue(drop.isCanceled(), "crafting input would have been dropped on the ground");
        var saved = player.copy();
        if (victory) {
            win(siege, team);
            var pending = siege.view().orElseThrow().revivals().get(builder.id());
            assertTrue(siege.revive(builder.id(), new Cell(0, 64, 0), p -> new ReturnPoint.Landing(true, 0, true, false),
                    p -> fail(), p -> true));
            data.recordRevival(builder.id(), pending, saved);
        } else {
            assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(present));
            assertTrue(restart(data).applyInventoryLoss(builder.id(), saved, () -> {}));
        }
        var delivered = new ArrayList<CompoundTag>();
        ObserverItems.deliver(saved.getCompound(Player.PERSISTED_NBT_TAG), item -> {
            delivered.add(item);
            return null;
        });
        assertEquals(victory ? List.of(cursor, input) : List.of(), delivered);
        ObserverItems.deliver(saved.copy().getCompound(Player.PERSISTED_NBT_TAG), item -> fail("duplicate"));
    }

    @Test
    void aBeaconPaymentDroppedDuringForcedCloseCannotEscapeTheLoss() {
        var data = new SiegeData(ZOMBIES);
        place(data, team);
        start(data, team);
        var siege = data.siege();
        destroyCore(siege, team);
        var player = new CompoundTag();
        var payment = new ArrayList<>(List.of("diamond"));
        var ground = new ArrayList<String>();
        Runnable close = () -> {
            var drop = new ItemTossEvent(null, null);
            ObserverItems.retainOverflow(drop, data, builder.id(), player, () -> fail("no later delivery"));
            if (!drop.isCanceled()) ground.addAll(payment);
            payment.clear();
        };
        var online = new Participant(builder.id(), builder.dimension(), true, false, notice ->
                SiegePlayers.beforeAnnouncement(notice.view(), builder.id(), () -> {}, () -> {},
                        () -> data.restoreCondition(builder.id(), player, () -> 20f, hp -> {}, () -> {},
                                () -> InventoryLoss.discard(mock(Inventory.class), mock(InventoryMenu.class),
                                        mock(AbstractContainerMenu.class), close, null))));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of(online, ally)));
        assertTrue(payment.isEmpty());
        assertTrue(ground.isEmpty());
        var laterDrop = new ItemTossEvent(null, null);
        ObserverItems.retainOverflow(laterDrop, data, builder.id(), player, () -> fail("ordinary drop"));
        assertFalse(laterDrop.isCanceled());
    }

    @Test
    void theServerDiscardsCarriedAndReturnedItemsBeforeSendingTheInventory() {
        var data = new SiegeData(ZOMBIES);
        var inventory = mock(Inventory.class);
        var personal = mock(InventoryMenu.class);
        var open = mock(AbstractContainerMenu.class);
        var carried = new ArrayList<>(List.of("sword", "shield", "helmet", "bag with iron"));
        var crafting = new ArrayList<>(List.of("sticks"));
        var cursor = new ArrayList<>(List.of("coal"));
        var personalCursor = new ArrayList<>(List.of("dirt"));
        var remote = new ArrayList<List<String>>();
        doAnswer(call -> { carried.clear(); return null; }).when(inventory).clearContent();
        doAnswer(call -> { crafting.clear(); return null; }).when(personal).clearCraftingContent();
        doAnswer(call -> { cursor.clear(); return null; }).when(open).setCarried(null);
        doAnswer(call -> { personalCursor.clear(); return null; }).when(personal).setCarried(null);
        doAnswer(call -> { remote.add(List.copyOf(carried)); return null; }).when(personal).sendAllDataToRemote();
        var drops = new ArrayList<String>();
        var inputs = new ArrayList<>(List.of("workbench input"));
        Runnable close = () -> {
            if (carried.isEmpty()) carried.addAll(inputs);
            else drops.addAll(inputs);
            drops.addAll(cursor);
            inputs.clear();
        };
        var player = new CompoundTag();
        var online = new Participant(builder.id(), builder.dimension(), true, false, notice -> {
            if (!notice.announcement()) return;
            SiegePlayers.beforeAnnouncement(notice.view(), builder.id(), () -> {}, () -> {},
                    () -> data.restoreCondition(builder.id(), player, () -> 1f, hp -> {}, () -> {},
                            () -> InventoryLoss.discard(inventory, personal, open, close, null)));
        });
        place(data, List.of(online));
        start(data, List.of(online));
        assertEquals(4, carried.size());
        assertTrue(remote.isEmpty());
        loseAlone(data, online);
        assertTrue(carried.isEmpty());
        assertTrue(inputs.isEmpty());
        assertTrue(crafting.isEmpty());
        assertTrue(cursor.isEmpty());
        assertTrue(personalCursor.isEmpty());
        assertTrue(drops.isEmpty());
        assertEquals(List.of(List.of()), remote);
        carried.add("new sword");
        data.onJoin(online);
        assertEquals(List.of("new sword"), carried);
    }

    @Test
    void participationSurvivesLogoutAndTheLastDefeatWipesCarriedItemsOnlyOnce() {
        var data = new SiegeData(ZOMBIES);
        place(data, team);
        data.onJoin(absent);
        assertFalse(data.siege().disconnected(absent, team));
        var battle = restart(data);
        var siege = battle.siege();
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        battle.onJoin(newcomer);
        var observer = new CompoundTag();
        assertTrue(siege.defenderDied(ally));
        battle.recordObserver(ally.id(), observer);
        ObserverItems.hold(observer.getCompound(Player.PERSISTED_NBT_TAG),
                MiningRecoveryTest.inventory("iron_axe", 1).getCompound(0));
        assertTrue(siege.defenderDied(builder));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of(builder, ally, newcomer)));

        var lost = restart(battle);
        for (var member : List.of(builder, ally, absent)) {
            var player = member == ally ? observer : new CompoundTag();
            var inventory = new ArrayList<>(List.of("helmet", "sword", "shield", "bag with iron", "cursor"));
            assertTrue(lost.applyInventoryLoss(member.id(), player, inventory::clear));
            assertTrue(inventory.isEmpty());
            ObserverItems.deliver(player.getCompound(Player.PERSISTED_NBT_TAG), item -> fail("old cursor"));
            inventory.add("new pickaxe");
            assertFalse(restart(lost).applyInventoryLoss(member.id(), player.copy(), inventory::clear));
            assertEquals(List.of("new pickaxe"), inventory);
        }
        for (var member : List.of(newcomer, participant(5))) {
            assertFalse(lost.applyInventoryLoss(member.id(), new CompoundTag(), () -> fail("never admitted")));
        }
    }
}
