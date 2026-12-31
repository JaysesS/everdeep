package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.world.Containers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

final class SiegeWalls implements Breach.World {
    private static final int CRACK_STAGES = 10;
    private static final int DISPLAY_RADIUS = 32;

    record Viewer(Vec3 position, Consumer<ClientboundBlockDestructionPacket> send) {
        boolean near(Cell part) {
            return position.distanceToSqr(part.x(), part.y(), part.z()) <= DISPLAY_RADIUS * DISPLAY_RADIUS;
        }
    }

    private final Level level;
    private final WallBlocks blocks;
    private final Supplier<List<Viewer>> viewers;
    private final Map<Cell, Integer> cracks = new HashMap<>();
    private final Map<Cell, Cell> doorBases = new HashMap<>();
    private int nextId = -1;
    private final ScaffoldSupports scaffolds;
    private final Set<BlockPos> connected = new HashSet<>();
    private final Set<BlockPos> supportedBefore = new HashSet<>();
    private ArrayDeque<BlockPos> pending;

    SiegeWalls(Level level, WallBlocks blocks, Supplier<List<Viewer>> viewers) {
        this.blocks = blocks;
        this.scaffolds = new ScaffoldSupports(blocks);
        this.level = level;
        this.viewers = viewers;
    }

    @Override
    public Breach.Block block(Cell part) {
        return blocks.material(SiegeData.pos(part));
    }

    @Override
    public boolean upperDoor(Cell part) {
        return blocks.upperDoor(SiegeData.pos(part));
    }

    @Override
    public void damaged(Cell part, Breach.Damage damage) {
        int strength = damage.block().strength();
        int stage = (int) ((long) CRACK_STAGES * (strength - damage.remaining()) / strength);
        var mark = crack(part, stage);
        var top = new Cell(part.x(), part.y() + 1, part.z());
        var other = upperDoor(top) ? crack(top, stage) : null;
        if (other != null) doorBases.put(top, part);
        for (var viewer : viewers.get()) {
            if (!viewer.near(part) && (other == null || !viewer.near(top))) continue;
            viewer.send.accept(mark);
            if (other != null) viewer.send.accept(other);
        }
    }

    private ClientboundBlockDestructionPacket crack(Cell part, int stage) {
        // Vanilla indexes crack animations by breaker, including a player's independent mining progress.
        int id = cracks.computeIfAbsent(part, ignored -> nextId--);
        return new ClientboundBlockDestructionPacket(id, SiegeData.pos(part), stage);
    }

    @Override
    public void clearDamage(Cell part) {
        removeCrack(part);
        var top = new Cell(part.x(), part.y() + 1, part.z());
        if (doorBases.remove(top, part)) removeCrack(top);
    }

    private void removeCrack(Cell part) {
        var id = cracks.remove(part);
        if (id != null) clear(part, id);
    }

    void changed(SiegeData data, Cell part) {
        if (data.siege().replaced(doorBases.getOrDefault(part, part), this)) data.setDirty();
    }

    void refresh(SiegeData data) {
        if (data.siege().restoreDoors(this)) data.setDirty();
        data.siege().breaches().forEach((part, damage) -> {
            if (!level.isLoaded(SiegeData.pos(part))) return;
            if (damage.block().equals(block(part))) damaged(part, damage);
            else changed(data, part);
        });
    }

    void clear() {
        cracks.forEach(this::clear);
        cracks.clear();
        doorBases.clear();
    }

    private void clear(Cell part, int id) {
        // A defender may have moved beyond the 32-block broadcast radius since the last hit.
        var packet = new ClientboundBlockDestructionPacket(id, SiegeData.pos(part), -1);
        for (var viewer : viewers.get()) viewer.send.accept(packet);
    }

    @Override
    public boolean removeWithoutDrops(Cell part) {
        pending = new ArrayDeque<>();
        try {
            var target = SiegeData.pos(part);
            checkNeighbors(target);
            var storage = level.getBlockEntity(target);
            if (!level.destroyBlock(target, false)) return false;
            // Chests spill on removal. Shulker boxes normally keep their items in the suppressed block drop.
            if (storage instanceof ShulkerBoxBlockEntity box) Containers.dropContents(level, target, box);
            while (!pending.isEmpty() || !connected.isEmpty()) {
                while (!pending.isEmpty()) settle(pending.remove());
                if (!connected.isEmpty()) settleScaffolds();
            }
            return true;
        } finally {
            pending = null;
            connected.clear();
            supportedBefore.clear();
        }
    }

    private void checkNeighbors(BlockPos pos) {
        var nearby = scaffolds.connectedAround(pos, connected);
        connected.addAll(nearby);
        supportedBefore.addAll(scaffolds.distances(nearby).keySet());
        checkAttachments(pos);
    }

    private void checkAttachments(BlockPos pos) {
        // Scaffolding has a solid top but no side support or soil for a chorus branch.
        if (blocks.isScaffold(pos)) {
            checkSupport(pos.above());
            return;
        }
        for (var direction : Direction.values()) checkSupport(pos.relative(direction));
        // A chorus branch checks the block below the adjoining stem.
        for (var direction : Direction.Plane.HORIZONTAL) checkSupport(pos.above().relative(direction));
    }

    private void checkSupport(BlockPos neighbor) {
        var before = blocks.support(neighbor);
        if (before != null && !before.scaffold() && before.survives() && !before.falling()) pending.add(neighbor);
    }

    private void settle(BlockPos pos) {
        var after = blocks.support(pos);
        if (after == null || after.scaffold()) return;
        if (after.falling()) {
            checkNeighbors(pos);
            blocks.fall(pos);
        } else if (!after.survives()) {
            checkNeighbors(pos);
            level.destroyBlock(pos, false);
        }
    }

    private void settleScaffolds() {
        var before = Set.copyOf(supportedBefore);
        supportedBefore.clear();
        // A trapdoor can close during removal and support a previously unstable scaffold.
        var remaining = scaffolds.distances(connected);
        connected.clear();
        remaining.forEach((pos, distance) -> {
            var state = blocks.support(pos);
            if (state != null && state.scaffold() && distance != state.distance()) {
                blocks.setDistance(pos, distance);
            }
        });
        for (var pos : before) {
            if (remaining.containsKey(pos)) continue;
            var state = blocks.support(pos);
            if (state == null || !state.scaffold()) continue;
            checkAttachments(pos);
            level.destroyBlock(pos, false);
        }
    }

    void onFall(Consumer<Boolean> dropItem) {
        if (pending != null) dropItem.accept(false);
    }

    static void secondaryDrops(BlockDropsEvent event) {
        var world = event.getLevel();
        if (event.getBreaker() != null || world.dimension() != Level.OVERWORLD) return;
        var server = world.getServer();
        if (server.isSameThread() && server.overworld() == world) SiegeData.get(server).walls(world).onDrops(event);
    }

    void onDrops(BlockDropsEvent event) {
        if (pending == null) return;
        // A piston head can destroy its base. The drops event precedes removal of the base.
        checkNeighbors(event.getPos());
        event.setCanceled(true);
    }
}
