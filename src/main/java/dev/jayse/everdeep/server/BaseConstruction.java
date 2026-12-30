package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Construction;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class BaseConstruction {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Everdeep.MOD_ID);
    private static final Supplier<AttachmentType<Construction>> PLACED = TYPES.register("construction",
            () -> AttachmentType.builder(() -> new Construction()).serialize(new ConstructionStorage()).build());
    private static final String FALLING = "everdeep_placed";
    private static final int REMOVE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BaseConstruction::placed);
    }

    private static String key(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    private static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel world)
                || world.dimension() != Level.OVERWORLD) return;
        var changes = event instanceof BlockEvent.EntityMultiPlaceEvent multi
                ? multi.getReplacedBlockSnapshots() : List.of(event.getBlockSnapshot());
        for (var change : changes) {
            var block = change.getCurrentState();
            if (block.isAir() || !change.getState().canBeReplaced() || change.getState().is(block.getBlock())) continue;
            for (var stack : player.getHandSlots()) {
                if (stack.getItem() instanceof BlockItem && block.getBlock().asItem() == stack.getItem()) {
                    mark(world, change.getPos(), key(block));
                    break;
                }
            }
        }
    }

    private static void mark(ServerLevel world, BlockPos pos, String block) {
        var chunk = world.getChunkAt(pos);
        chunk.getData(PLACED).placed(SiegeData.cell(pos), block);
        chunk.setUnsaved(true);
    }

    public static void changed(LevelChunk chunk, BlockPos pos, BlockState before, BlockState after) {
        if (before == null || before.is(after.getBlock()) || !(chunk.getLevel() instanceof ServerLevel world)
                || world.dimension() != Level.OVERWORLD || !chunk.hasData(PLACED)) return;
        var marks = chunk.getData(PLACED);
        var part = SiegeData.cell(pos);
        if (before.is(Blocks.MOVING_PISTON) && marks.matches(part, key(after))) return;
        if (before.getBlock() instanceof PistonBaseBlock && after.is(Blocks.MOVING_PISTON)) return;
        if (marks.replaced(part)) chunk.setUnsaved(true);
    }

    public static void piston(Level level, BlockEntity entity) {
        if (!(level instanceof ServerLevel world) || world.dimension() != Level.OVERWORLD
                || !(entity instanceof PistonMovingBlockEntity piston) || piston.isSourcePiston()) return;
        var to = entity.getBlockPos();
        var from = to.relative(piston.getMovementDirection().getOpposite());
        var chunk = world.getChunkAt(from);
        if (!chunk.hasData(PLACED)) return;
        var block = key(piston.getMovedState());
        boolean moved = chunk.getData(PLACED).take(SiegeData.cell(from), block);
        chunk.setUnsaved(true);
        if (moved) mark(world, to, block);
    }

    public static void falling(FallingBlockEntity entity, BlockState state) {
        if (!(entity.level() instanceof ServerLevel world) || world.dimension() != Level.OVERWORLD) return;
        var pos = entity.blockPosition();
        var chunk = world.getChunkAt(pos);
        if (chunk.hasData(PLACED) && chunk.getData(PLACED).matches(SiegeData.cell(pos), key(state))) {
            entity.getPersistentData().putString(FALLING, key(state));
        }
    }

    public static void landed(FallingBlockEntity entity, BlockPos pos, BlockState state) {
        if (!(entity.level() instanceof ServerLevel world) || world.dimension() != Level.OVERWORLD) return;
        var block = entity.getPersistentData().getString(FALLING);
        if (!block.equals(key(state))) return;
        var chunk = world.getChunkAt(pos);
        chunk.getData(PLACED).landed(SiegeData.cell(pos), block, key(world.getBlockState(pos)));
        chunk.setUnsaved(true);
    }

    static void loseBase(ServerLevel level, Cell center) {
        int radius = Siege.BASE_RADIUS;
        for (int x = (center.x() - radius) >> 4; x <= (center.x() + radius) >> 4; x++) {
            for (int z = (center.z() - radius) >> 4; z <= (center.z() + radius) >> 4; z++) {
                var chunk = level.getChunk(x, z);
                if (chunk.hasData(PLACED)) {
                    chunk.getData(PLACED).demolish(center, part -> {
                        var pos = SiegeData.pos(part);
                        if (level.getBlockEntity(pos) instanceof PistonMovingBlockEntity moving) {
                            return key(moving.getMovedState());
                        }
                        return key(level.getBlockState(pos));
                    }, part -> remove(level, SiegeData.pos(part)));
                }
            }
        }
    }

    static void remove(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            var other = pos.relative(ChestBlock.getConnectedDirection(state));
            var remaining = level.getBlockState(other);
            if (remaining.is(state.getBlock()) && remaining.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    && other.relative(ChestBlock.getConnectedDirection(remaining)).equals(pos)) {
                level.setBlock(other, remaining.setValue(ChestBlock.TYPE, ChestType.SINGLE), REMOVE_FLAGS);
            }
        }
        if (level.getBlockEntity(pos) instanceof Container ownSlots) ownSlots.clearContent();
        if (state.hasBlockEntity()) level.removeBlockEntity(pos);
        level.setBlock(pos, state.getFluidState().createLegacyBlock(), REMOVE_FLAGS);
    }
}
