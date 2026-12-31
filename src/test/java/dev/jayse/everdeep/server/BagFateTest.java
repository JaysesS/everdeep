package dev.jayse.everdeep.server;

import dev.jayse.everdeep.gear.GearItem;
import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.MiningPortals;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BagFateTest implements Expeditions.Travel {
    private final Cell core = new Cell(0, 70, 0);
    private final Cell entrance = new Cell(15, 70, -5);
    private final Cell exit = new Cell(0, 85, 0);
    private final UUID enemy = new UUID(33, 1);
    private final List<Participant.Notice> minerNotices = new ArrayList<>();
    private final List<Participant.Notice> allyNotices = new ArrayList<>();
    private final Participant miner = new Participant(new UUID(31, 1), OVERWORLD, true, false, this::receive);
    private final Participant ally = new Participant(new UUID(31, 2), OVERWORLD, true, false, allyNotices::add);
    private final List<Participant> team = List.of(miner, ally);
    private final Wave wave = new Wave(1, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
    private SiegeData data = new SiegeData(new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave)));
    private ReturnPoint position = new ReturnPoint(OVERWORLD, entrance);
    private CompoundTag persistent = new CompoundTag();
    private ListTag inventory = new ListTag();
    private final ListTag original = new ListTag();
    private final List<ListTag> sent = new ArrayList<>();

    private void receive(Participant.Notice notice) {
        if (notice.announcement()) SiegePlayers.beforeAnnouncement(notice.view(), miner.id(), () -> {}, () -> {},
                () -> data.restoreCondition(miner.id(), persistent, () -> 1f, hp -> {}, () -> {}, this::discard));
        minerNotices.add(notice);
    }

    private InventoryMenu personalMenu() {
        var menu = mock(InventoryMenu.class);
        doAnswer(call -> sent.add(inventory.copy())).when(menu).sendAllDataToRemote();
        return menu;
    }

    private void discard() {
        var carried = mock(Inventory.class);
        var menu = personalMenu();
        doAnswer(call -> { inventory.clear(); return null; }).when(carried).clearContent();
        InventoryLoss.discard(carried, menu, menu, () -> fail(), null);
    }

    @Override public Cell preparePlatform() { return exit; }
    @Override public MiningPortals.Site portals() { return MiningRecoveryTest.readyPlatform(exit).site(); }
    @Override public ReturnPoint.Surface surfaceExit(Cell gate) { return fail(); }
    @Override public ReturnPoint.Landing inspect(ReturnPoint point) {
        return new ReturnPoint.Landing(true, 0, true, point.feet().equals(exit));
    }
    @Override public boolean move(ReturnPoint target) {
        position = target;
        return true;
    }

    private CompoundTag full(int slot, Bag.Kind kind, GearRarity rarity, String material) {
        var item = new CompoundTag();
        item.putByte("Slot", (byte) slot);
        item.putString("id", "everdeep:" + kind.path());
        item.putInt("count", 1);
        var components = new CompoundTag();
        components.put("everdeep:gear_rarity", GearItem.RARITY.encodeStart(NbtOps.INSTANCE, rarity).getOrThrow());
        var cells = new ListTag();
        for (int i = 0; i < new Bag(kind, rarity).slots(); i++) {
            var stack = new CompoundTag();
            stack.putString("id", material);
            stack.putInt("count", 64 - i);
            var entry = new CompoundTag();
            entry.putInt("slot", i);
            entry.put("item", stack);
            cells.add(entry);
        }
        components.put("minecraft:container", cells);
        item.put("components", components);
        return item;
    }

    private void carryBothBagsAndFall(boolean withCursor) throws IOException {
        original.add(full(5, Bag.Kind.MINERS_BAG, GearRarity.EPIC, "minecraft:raw_iron"));
        original.add(full(150, Bag.Kind.BACKPACK, GearRarity.LEGENDARY, "minecraft:cobblestone"));
        inventory = original.copy();
        var siege = data.siege();
        assertEquals(Expeditions.Result.ENTERED, siege.useGate(miner.id(), position.dimension(), entrance, this));
        assertEquals(MINING, position.dimension());
        MiningWorlds.entered(persistent, siege.expeditions().generation(), entrance);
        reconnect();
        checkBothBags(sent.getLast());
        assertEquals(original, inventory);
        assertEquals(Expeditions.Result.RETURNED, siege.useGate(miner.id(), position.dimension(), exit, this));
        assertEquals(new ReturnPoint(OVERWORLD, entrance), position);
        assertEquals(original, inventory);
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertTrue(siege.deploy(group -> enemy));
        var death = new LivingDeathEvent(null, null);
        assertTrue(SiegePlayers.interceptDeath(death, siege, miner));
        assertTrue(death.isCanceled());
        data.recordObserver(miner.id(), persistent);
        if (withCursor) ObserverItems.hold(observation(), cursorBag());
        assertTrue(siege.watchOnly(miner.id()));
        assertFalse(data.onLogout(miner, List.of(ally), () -> {}));
    }

    private CompoundTag observation() {
        return persistent.getCompound(Player.PERSISTED_NBT_TAG);
    }

    private CompoundTag roundTrip(CompoundTag saved) throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(saved, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private void reconnect() throws IOException {
        var saved = new CompoundTag();
        saved.putString("Dimension", position.dimension() == MINING ? "everdeep:mining" : "minecraft:overworld");
        saved.put("Inventory", inventory);
        saved.put("NeoForgeData", persistent);
        saved = roundTrip(saved);
        persistent = saved.getCompound("NeoForgeData");
        inventory = saved.getList("Inventory", Tag.TAG_COMPOUND).copy();
        var loaded = MiningWorlds.redirect(saved, data, miner.id(), persistent, inventory::clear);
        assertEquals(saved.getString("Dimension"), loaded.getString("Dimension"));
        personalMenu().sendAllDataToRemote();
        data.restoreCondition(miner.id(), persistent, () -> 1f, hp -> {}, () -> {}, this::discard);
        if (data.siege().view().filter(view -> view.revivals().containsKey(miner.id())).isPresent()) revive();
        data.onJoin(new Participant(miner.id(), position.dimension(), true, false, this::receive));
    }

    private void revive() {
        var siege = data.siege();
        int before = sent.size();
        assertTrue(ObserverReturn.returnWithItems(data, miner.id(), persistent,
                () -> siege.revive(miner.id(), core, this::inspect, this::surfaceExit, this::move),
                tag -> {
                    assertEquals(cursorBag(), tag);
                    tag.putByte("Slot", (byte) 0);
                    inventory.add(0, tag);
                    return null;
                }, personalMenu()));
        assertTrue(data.canClaimItems(observation()));
        assertEquals(before + 1, sent.size());
        checkBothBags(sent.getLast());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void scenario28AnObserverKeepsExactlyTheOriginalSlotsThroughAWinAndRejoin(boolean withCursor) throws IOException {
        carryBothBagsAndFall(withCursor);
        reconnect();
        assertEquals(Siege.Admission.OBSERVER, minerNotices.getLast().view().admission(miner.id()));
        assertFalse(data.canClaimItems(observation()));
        assertEquals(original, sent.getLast());
        assertEquals(original, inventory);
        var siege = data.siege();
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertFalse(ObserverReturn.returnWithItems(data, miner.id(), persistent,
                () -> false, tag -> fail("delivery before teleport"), personalMenu()));
        assertFalse(data.canClaimItems(observation()));
        revive();
        assertTrue(siege.openVote(team));
        assertEquals(Siege.Admission.VOTER, minerNotices.getLast().view().admission(miner.id()));
        assertEquals(minerNotices.getLast().view(), allyNotices.getLast().view());
        var expected = original.copy();
        if (withCursor) {
            var cursor = cursorBag();
            cursor.putByte("Slot", (byte) 0);
            expected.add(0, cursor);
        }
        assertEquals(expected, sent.getLast());
        assertEquals(expected, inventory);
        restart();
        reconnect();
        assertAlreadyRevived();
        assertEquals(expected, sent.getLast());
        checkBothBags(sent.getLast());
        assertEquals(expected, inventory);
    }

    @Test
    void victoryWhileOfflineKeepsTheSameBagsWhenTheObserverReturnsAfterRestart() throws IOException {
        carryBothBagsAndFall(false);
        var online = List.of(ally);
        var siege = data.siege();
        assertTrue(siege.enemyDied(enemy, online));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
        assertEquals(Siege.Admission.VOTER, allyNotices.getLast().view().admission(ally.id()));
        assertEquals(Siege.Admission.RETURNING, allyNotices.getLast().view().admission(miner.id()));
        restart();
        reconnect();
        assertEquals(Siege.Admission.VOTER, minerNotices.getLast().view().admission(miner.id()));
        assertEquals(original, sent.getLast());
        reconnect();
        assertEquals(original, inventory);
        assertAlreadyRevived();
    }

    private void assertAlreadyRevived() {
        assertFalse(ObserverReturn.returnWithItems(data, miner.id(), persistent,
                () -> fail("second teleport"), extra -> fail("second delivery"), personalMenu()));
        ObserverItems.deliver(observation(), extra -> fail("duplicate"));
    }

    private void restart() throws IOException {
        data = SiegeData.load(roundTrip(data.save(new CompoundTag(), null)), ZOMBIES);
        assertTrue(data.readable());
    }

    private CompoundTag cursorBag() {
        var cursor = full(0, Bag.Kind.MINERS_BAG, GearRarity.RARE, "minecraft:diamond");
        cursor.remove("Slot");
        return cursor;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void scenario28DefeatClearsBothBagsAndTheCursorBeforeShowingTheInventory(boolean late) throws IOException {
        carryBothBagsAndFall(true);
        if (!late) {
            reconnect();
            assertEquals(Siege.Admission.OBSERVER, minerNotices.getLast().view().admission(miner.id()));
            assertEquals(original, sent.getLast());
        }
        sent.clear();
        var siege = data.siege();
        assertTrue(siege.defenderDied(ally));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(late ? List.of(ally) : team));
        if (late) {
            assertEquals(original, inventory);
            assertTrue(sent.isEmpty());
            restart();
            reconnect();
        }
        assertEquals(Siege.Admission.DEFEATED, minerNotices.getLast().view().admission(miner.id()));
        assertEquals(Siege.Admission.DEFEATED, allyNotices.getLast().view().admission(ally.id()));
        assertEquals(allyNotices.getLast().view(), minerNotices.getLast().view());
        assertEquals(List.of(new ListTag()), sent);
        assertTrue(inventory.isEmpty());
        ObserverItems.deliver(observation(), extra -> fail("lost bag returned"));

        var replacement = full(5, Bag.Kind.BACKPACK, GearRarity.COMMON, "minecraft:stone");
        inventory.add(replacement);
        restart();
        reconnect();
        assertEquals(List.of(replacement), inventory);
        assertEquals(inventory, sent.getLast());
        ObserverItems.deliver(observation(), extra -> fail("lost bag returned after reload"));
    }

    private void checkBothBags(ListTag visible) {
        var owner = new SavedInventory(visible);
        owner.check(5, Bag.Kind.MINERS_BAG, GearRarity.EPIC, "minecraft:raw_iron");
        owner.check(Inventory.SLOT_OFFHAND, Bag.Kind.BACKPACK, GearRarity.LEGENDARY, "minecraft:cobblestone");
    }

    private record SavedInventory(ListTag items) implements Bag.Owner<CompoundTag> {
        @Override public CompoundTag item(int slot) {
            int stored = slot == Inventory.SLOT_OFFHAND ? 150 : slot;
            for (var entry : items) {
                var tag = (CompoundTag) entry;
                if (Byte.toUnsignedInt(tag.getByte("Slot")) == stored) return tag;
            }
            return fail("Missing item in slot " + slot);
        }

        @Override public Bag bag(CompoundTag item) {
            var rarity = item.getCompound("components").get("everdeep:gear_rarity");
            var kind = switch (item.getString("id")) {
                case "everdeep:miners_bag" -> Bag.Kind.MINERS_BAG;
                case "everdeep:backpack" -> Bag.Kind.BACKPACK;
                default -> throw new AssertionError(item);
            };
            return new Bag(kind, GearItem.RARITY.parse(NbtOps.INSTANCE, rarity).getOrThrow());
        }

        @Override public List<CompoundTag> contents(CompoundTag item) {
            var cells = item.getCompound("components").getList("minecraft:container", Tag.TAG_COMPOUND);
            var contents = new ArrayList<CompoundTag>(Collections.nCopies(cells.size(), null));
            for (int i = 0; i < cells.size(); i++) {
                var entry = cells.getCompound(i);
                contents.set(entry.getInt("slot"), entry.getCompound("item"));
            }
            return contents;
        }

        @Override public void save(CompoundTag item, List<CompoundTag> contents) {
            fail("Opening a bag must not overwrite it");
        }

        void check(int slot, Bag.Kind kind, GearRarity rarity, String material) {
            var session = Siege.openBag(this, slot).orElseThrow();
            var bag = session.open().bag();
            assertEquals(new Bag(kind, rarity), bag);
            var slots = new ArrayList<CompoundTag>(Collections.nCopies(bag.slots(), null));
            session.bind(slots, change -> {});
            for (int i = 0; i < slots.size(); i++) {
                assertNotNull(slots.get(i));
                assertEquals(material, slots.get(i).getString("id"));
                assertEquals(64 - i, slots.get(i).getInt("count"));
            }
        }
    }
}
