package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryLossTest {
    private static Participant participant(int id) {
        return new Participant(new UUID(10, id), Siege.Dimension.OVERWORLD, true, false, notice -> {});
    }

    private final Participant builder = participant(1);
    private final Participant ally = participant(2);
    private final Participant absent = participant(3);
    private final Participant newcomer = participant(4);
    private final List<Participant> team = List.of(builder, ally);

    private void place(SiegeData data, List<Participant> present) {
        var target = new Siege.Target(new Cell(0, 64, 0), new Cell(0, 63, 0));
        assertEquals(Siege.Placement.PLACED, data.siege().placeCore(target, Siege.Dimension.OVERWORLD, true, target,
                new Siege.Site() {
                    public boolean freeAndSupported(Cell part) { return true; }
                    public boolean install(List<Cell> parts) { return true; }
                }, present));
    }

    private SiegeData restart(SiegeData data) {
        return SiegeData.load(data.save(new CompoundTag(), null), null);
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
        var data = new SiegeData();
        place(data, team);
        start(data, team);
        var siege = data.siege();
        var player = new CompoundTag();
        assertTrue(siege.defenderDied(ally));
        data.recordObserver(ally.id(), player);
        data.onJoin(newcomer);
        var present = List.of(builder, newcomer);
        var enemies = new ArrayList<UUID>();
        assertTrue(siege.deploy(group -> {
            enemies.add(new UUID(44, enemies.size()));
            return enemies.getLast();
        }));
        for (var enemy : enemies) assertTrue(siege.enemyDied(enemy, present));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(present));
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
        login.restoreCondition(ally.id(), player, () -> 1f, hp -> fail(), () -> {});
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
        var data = new SiegeData();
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
        var data = new SiegeData();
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

    @Test
    void aLegacyBattleChargesKnownDefendersOnCoreLossButNotPastDefeatsOrSpectators() {
        var data = new SiegeData();
        var spectator = new Participant(newcomer.id(), newcomer.dimension(), true, true, n -> {});
        var present = List.of(builder, ally, spectator);
        place(data, present);
        start(data, present);
        var legacy = data.save(new CompoundTag(), null);
        legacy.remove("siegeMembers");
        legacy.remove("inventoryLosses");
        var battle = SiegeData.load(legacy, null);
        battle.onJoin(spectator);
        var siege = battle.siege();
        assertFalse(siege.disconnected(ally, List.of(builder, spectator)));
        var attacks = new ArrayList<CoreAttack>();
        assertTrue(siege.deploy(group -> {
            var id = new UUID(88, attacks.size());
            attacks.add(new CoreAttack(id, 0, 65, 0, p -> true));
            return id;
        }));
        var player = new CompoundTag();
        var inventory = new ArrayList<>(List.of("helmet", "sword", "shield"));
        var online = new Participant(builder.id(), builder.dimension(), true, false, notice -> {
            if (notice.view().stage() == Siege.Stage.DEFEAT) {
                assertTrue(battle.applyInventoryLoss(builder.id(), player, inventory::clear));
            }
        });
        var remaining = List.of(online, spectator);
        for (int tick = 0; tick < 100000 && !siege.view().orElseThrow().defeatPending(); tick += CoreAttack.INTERVAL) {
            siege.strikeCore(tick, attacks, remaining);
        }
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(remaining));
        assertTrue(inventory.isEmpty());
        var lost = restart(battle);
        assertTrue(lost.applyInventoryLoss(ally.id(), new CompoundTag(), () -> {}));
        assertFalse(lost.applyInventoryLoss(spectator.id(), new CompoundTag(), () -> fail("spectator")));
        var oldDefeat = lost.save(new CompoundTag(), null);
        oldDefeat.remove("siegeMembers");
        oldDefeat.remove("inventoryLosses");
        var upgraded = SiegeData.load(oldDefeat, null);
        assertFalse(upgraded.applyInventoryLoss(builder.id(), new CompoundTag(), () -> fail("retroactive loss")));
    }

    @Test
    void logoutDuringPreparationPersistsAdmissionBeforeThePlayerFile() {
        var data = new SiegeData();
        place(data, List.of(builder));
        var disk = data.save(new CompoundTag(), null);
        data.setDirty(false);
        data.onJoin(absent);
        assertTrue(data.isDirty());
        assertFalse(data.onLogout(absent, List.of(builder), () -> disk.merge(data.save(new CompoundTag(), null))));
        var next = SiegeData.load(disk, null);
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
        var data = new SiegeData();
        var dead = new Participant(ally.id(), ally.dimension(), false, false, n -> {});
        var spectator = new Participant(newcomer.id(), newcomer.dimension(), true, true, n -> {});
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
    void theServerDiscardsCarriedAndReturnedItemsBeforeSendingTheInventory() {
        var data = new SiegeData();
        var inventory = mock(Inventory.class);
        var personal = mock(InventoryMenu.class);
        var open = mock(AbstractContainerMenu.class);
        var close = mock(Runnable.class);
        var player = new CompoundTag();
        var online = new Participant(builder.id(), builder.dimension(), true, false, notice -> {
            if (!notice.announcement()) return;
            SiegePlayers.beforeAnnouncement(notice.view(), () -> {}, () -> {},
                    () -> data.applyInventoryLoss(builder.id(), player,
                            () -> InventoryLoss.discard(inventory, personal, open, close, null)));
        });
        place(data, List.of(online));
        start(data, List.of(online));
        verifyNoInteractions(inventory, personal, open, close);
        loseAlone(data, online);
        var order = inOrder(inventory, personal, open, close);
        order.verify(open).setCarried(null);
        order.verify(personal).setCarried(null);
        order.verify(personal).clearCraftingContent();
        order.verify(inventory).clearContent();
        order.verify(close).run();
        order.verify(inventory).clearContent();
        order.verify(inventory).setChanged();
        order.verify(personal).sendAllDataToRemote();
        verifyNoMoreInteractions(open);
        data.onJoin(online);
        verify(personal, times(1)).sendAllDataToRemote();
    }

    @Test
    void participationSurvivesLogoutAndTheLastDefeatWipesCarriedItemsOnlyOnce() {
        var data = new SiegeData();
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
