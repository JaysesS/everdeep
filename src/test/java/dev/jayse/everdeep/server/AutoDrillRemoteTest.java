package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.HandDrill;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillRemoteTest implements AutoDrill.Ground {
    private static final String STONE = "minecraft:cobblestone";
    private static final String DIAMOND = "minecraft:diamond";
    private final Cell core = new Cell(-4, 70, 10);
    private final Cell machine = new Cell(15, 75, -1);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(new UUID(48, 1), OVERWORLD, true, false, left::add),
            new Participant(new UUID(48, 2), OVERWORLD, true, false, right::add));
    private Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 2, core, ZOMBIES)));
    private final Set<Cell> removed = new HashSet<>();
    private final Cell diamond = new Cell(16, 74, 0);
    private final Set<ChunkPos> loaded = new HashSet<>();
    private final Set<ChunkPos> requests = new HashSet<>();
    private boolean bedrock;
    private boolean missing;
    private final Set<ChunkPos> area = Set.of(new ChunkPos(0, -1), new ChunkPos(0, 0),
            new ChunkPos(1, -1), new ChunkPos(1, 0));

    @Override public AutoDrill.Presence presence(Cell pos) {
        if (!loaded.contains(new ChunkPos(pos.x() >> 4, pos.z() >> 4))) return AutoDrill.Presence.UNLOADED;
        return missing ? AutoDrill.Presence.MISSING : AutoDrill.Presence.INSTALLED;
    }

    @Override public boolean loaded(Cell first, Cell last) {
        return AutoDrillBlock.holdChunks(first, last, (type, chunk, distance, owner) -> {
            assertEquals(1, type.timeout());
            assertEquals(0, distance);
            assertEquals(chunk, owner);
            requests.add(chunk);
        }, loaded::contains);
    }

    @Override public AutoDrill.Target target(Cell part) {
        assertTrue(loaded.contains(new ChunkPos(part.x() >> 4, part.z() >> 4)));
        if (bedrock) return AutoDrill.Surface.BARRIER;
        if (part.equals(diamond)) return new AutoDrill.Rock(3, HandDrill.Level.IRON);
        if (part.y() == 74 && part.z() > 1 && part.x() < 19) return AutoDrill.Surface.AIR;
        return new AutoDrill.Rock(1.5f, HandDrill.Level.IRON);
    }

    @Override public Optional<Map<String, Integer>> mine(Cell part, HandDrill.Level tool) {
        assertTrue(loaded.contains(new ChunkPos(part.x() >> 4, part.z() >> 4)));
        assertTrue(removed.add(part));
        return Optional.of(Map.of(part.equals(diamond) ? DIAMOND : STONE, 1));
    }

    private AutoDrill.State state() { return siege.drillAt(machine).orElseThrow(); }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            requests.clear();
            for (var cell : siege.installedDrills()) siege.runDrill(cell, this, team);
            loaded.retainAll(requests);
        }
    }

    @Test
    void aMissingBlockCannotHoldAnEmptyWorksiteForever() {
        assertTrue(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        assertEquals(1, siege.fuelDrill(machine, 1));
        loaded.addAll(area);
        run(1);
        var saved = state();
        assertEquals(1, saved.progress());
        loaded.remove(new ChunkPos(1, 0));
        missing = true;
        run(1);
        assertTrue(requests.isEmpty());
        loaded.clear();
        run(10);
        assertTrue(requests.isEmpty());
        assertEquals(saved, state());
        assertTrue(removed.isEmpty());

        loaded.addAll(area);
        missing = false;
        run(1);
        assertEquals(area, requests);
        assertEquals(saved.progress() + 1, state().progress());
        assertEquals(saved.fuel(), state().fuel());
    }

    @Test
    void onlyWorkingDrillsKeepTheirOwnChunksAndTheSharedChunk() {
        var second = new Cell(24, 75, 4);
        assertTrue(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        assertTrue(siege.installDrill(MINING, second, GearRarity.COMMON, () -> true));
        run(1);
        assertTrue(requests.isEmpty());
        assertEquals(1, siege.fuelDrill(machine, 1));
        assertEquals(1, siege.fuelDrill(second, 1));
        run(1);
        assertEquals(area, requests);
        loaded.add(new ChunkPos(1, 0));
        run(1);
        assertEquals(area, requests);
        assertEquals(0, state().progress());
        assertEquals(1, siege.drillAt(second).orElseThrow().progress());
        assertTrue(siege.dismantleDrill(machine, () -> true).isPresent());
        run(1);
        assertEquals(Set.of(new ChunkPos(1, 0)), requests);
        assertEquals(2, siege.drillAt(second).orElseThrow().progress());
        siege.restoreExpeditions(new Expeditions(1, 2, null, Map.of()));
        run(1);
        assertTrue(requests.isEmpty());
        assertEquals(2, siege.drillAt(second).orElseThrow().progress());
    }

    @Test
    void noRequestsWithoutACoreOrAfterTheLastDefenderFalls() {
        var idle = new Siege(ZOMBIES);
        assertTrue(idle.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        assertEquals(1, idle.fuelDrill(machine, 1));
        assertFalse(idle.runDrill(machine, this, team));
        assertTrue(requests.isEmpty());

        assertTrue(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        assertEquals(1, siege.fuelDrill(machine, 1));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertTrue(siege.defenderDied(team.getFirst()));
        run(1);
        assertEquals(area, requests);
        assertTrue(siege.defenderDied(team.getLast()));
        run(1);
        assertTrue(requests.isEmpty());
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        run(1);
        assertTrue(requests.isEmpty());
    }

    @Test
    void aCompletelyBlockedDrillReleasesTheAreaEvenWithCoalLeft() {
        bedrock = true;
        assertTrue(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        assertEquals(1, siege.fuelDrill(machine, 1));
        long fuel = state().fuel();
        loaded.addAll(area);
        run(1);
        assertEquals(area, requests);
        run(1);
        assertTrue(requests.isEmpty());
        assertTrue(removed.isEmpty());
        assertEquals(fuel, state().fuel());
    }

    @Test
    void exhaustedFuelReleasesTheWorksiteUntilRefueled() {
        assertTrue(siege.installDrill(MINING, machine, GearRarity.EPIC, 1, () -> true));
        loaded.addAll(area);
        run(2 * state().seconds() * 20);
        assertEquals(0, state().fuel());
        assertEquals(1, removed.size());
        run(1);
        assertTrue(requests.isEmpty());
        assertEquals(1, siege.fuelDrill(machine, 1));
        run(1);
        assertEquals(area, requests);
        assertEquals(1, removed.size());
        loaded.addAll(requests);
        run(1);
        assertEquals(65, removed.size());
        assertEquals(1, state().depth());
        assertEquals(0, state().fuel());
        run(1);
        assertTrue(requests.isEmpty());
    }

    @Test
    void scenario48BothDefendersSeeTheFullRemoteShipmentAndResumeWithOneTickLeft() {
        var miners = team.stream().map(p -> new Participant(p.id(), MINING, true, false, p.receive())).toList();
        assertTrue(siege.deliver(STONE, 1_000_000, miners));
        assertTrue(siege.installDrill(MINING, machine, GearRarity.EPIC, () -> true));
        assertEquals(3, siege.fuelDrill(machine, 3));
        var initial = state();
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertEquals(Siege.Stage.BATTLE, siege.view().orElseThrow().stage());
        for (var player : team) assertTrue(siege.openStorage(player, core, player.id()));
        run(1);
        assertEquals(area, requests);
        assertEquals(initial, state());

        loaded.addAll(requests);
        int ticks = initial.seconds() * 20;
        run(2 * ticks);
        assertEquals(65, removed.size());
        assertTrue(removed.contains(diamond));
        assertEquals(1, state().depth());
        assertEquals(initial.fuel() - 65, state().fuel());
        var stock = Map.of(STONE, BigInteger.valueOf(1_000_064), DIAMOND, BigInteger.ONE);
        assertEquals(stock, left.getLast().view().assets().stock());
        assertEquals(stock, right.getLast().view().assets().stock());

        run(ticks - 1);
        var saved = state();
        assertEquals(ticks - 1, saved.progress());
        assertFalse(siege.disconnected(team.getFirst(), List.of(team.getLast())));
        assertTrue(siege.disconnected(team.getLast(), List.of()));
        var tag = new SiegeData(siege).save(new CompoundTag(), null);
        siege = SiegeData.load(tag, ZOMBIES).siege();
        assertTrue(siege.paused());
        team.forEach(siege::onJoin);
        assertTrue(left.getLast().paused());
        assertTrue(right.getLast().paused());
        assertEquals(stock, left.getLast().view().assets().stock());
        assertEquals(stock, right.getLast().view().assets().stock());
        loaded.clear();
        run(20_000);
        assertTrue(requests.isEmpty());
        assertEquals(saved, state());
        assertTrue(siege.resume(team.getFirst().id(), siege.battleId(), team));
        for (var player : team) assertTrue(siege.openStorage(player, core, player.id()));
        run(1);
        assertEquals(area, requests);
        assertEquals(saved, state());
        assertEquals(65, removed.size());

        loaded.addAll(requests);
        run(1);
        assertEquals(2, state().depth());
        assertEquals(saved.fuel() - 81, state().fuel());
        assertEquals(146, removed.size());
        var after = Map.of(STONE, BigInteger.valueOf(1_000_145), DIAMOND, BigInteger.ONE);
        assertEquals(after, left.getLast().view().assets().stock());
        assertEquals(after, right.getLast().view().assets().stock());
    }
}
