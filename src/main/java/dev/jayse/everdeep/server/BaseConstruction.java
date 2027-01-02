package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Construction;
import dev.jayse.everdeep.siege.Siege;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.PistonType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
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
    }

    private static String key(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    public static Construction.Placement begin(Level level, BlockPos pos, BlockState requested) {
        return new Construction.Placement(SiegeData.cell(pos), key(level.getBlockState(pos)), key(requested));
    }

    public static void placed(Level level, BlockPos origin, Construction.Placement placement, LivingEntity placer) {
        if (!(placer instanceof ServerPlayer) || !(level instanceof ServerLevel world)
                || world.dimension() != Level.OVERWORLD || placement == null
                || !placement.part().equals(SiegeData.cell(origin))) return;
        if (!confirm(world, origin, placement) || !world.captureBlockSnapshots) return;
        // For multi-block placements only, e.g. a bed's head or a door's upper half.
        for (var change : world.capturedBlockSnapshots) {
            var pos = change.getPos();
            if (origin.distManhattan(pos) == 1) {
                confirm(world, pos, new Construction.Placement(SiegeData.cell(pos), key(change.getState()), placement.requested()));
            }
        }
    }

    private static boolean confirm(ServerLevel world, BlockPos pos, Construction.Placement placement) {
        var chunk = world.getChunkAt(pos);
        if (!placement.confirm(chunk.getData(PLACED), key(world.getBlockState(pos)))) return false;
        chunk.setUnsaved(true);
        return true;
    }

    static boolean marked(LevelChunk chunk, Cell part, String block) {
        return chunk.hasData(PLACED) && chunk.getData(PLACED).matches(part, block);
    }

    static boolean marked(ServerLevel level, BlockPos pos) {
        return level.dimension() == Level.OVERWORLD && level.isLoaded(pos)
                && marked(level.getChunkAt(pos), SiegeData.cell(pos), key(level.getBlockState(pos)));
    }

    static boolean marked(FallingBlockEntity entity) {
        return entity.getPersistentData().contains(FALLING);
    }

    public static boolean allowRemovalCallback(LevelChunk chunk, BlockPos pos) {
        if (!(chunk.getLevel() instanceof ServerLevel world) || world.dimension() != Level.OVERWORLD
                || !chunk.hasData(PLACED)) return true;
        return chunk.getData(PLACED).allowRemovalCallback(SiegeData.cell(pos));
    }

    public static void changed(LevelChunk chunk, BlockPos pos, BlockState before, BlockState after) {
        if (before == null || before.is(after.getBlock()) || !(chunk.getLevel() instanceof ServerLevel world)
                || world.dimension() != Level.OVERWORLD) return;
        var part = SiegeData.cell(pos);
        if (!before.isAir() && world.getServer().isSameThread() && world.getServer().overworld() == world) {
            var data = SiegeData.get(world.getServer());
            if (data.readable()) data.walls(world).changed(data, part);
        }
        if (!chunk.hasData(PLACED)) return;
        var marks = chunk.getData(PLACED);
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
        var source = chunk.getData(PLACED);
        if (!source.matches(SiegeData.cell(from), block)) return;
        var target = world.getChunkAt(to);
        source.push(SiegeData.cell(from), block, target.getData(PLACED), SiegeData.cell(to));
        chunk.setUnsaved(true);
        target.setUnsaved(true);
    }

    public static void falling(FallingBlockEntity entity, BlockState state) {
        if (!(entity.level() instanceof ServerLevel world) || world.dimension() != Level.OVERWORLD) return;
        if (world.getServer().isSameThread() && world.getServer().overworld() == world) {
            SiegeData.get(world.getServer()).walls(world).onFall(value -> entity.dropItem = value);
        }
        var pos = entity.blockPosition();
        var chunk = world.getChunkAt(pos);
        if (!chunk.hasData(PLACED)) return;
        String carried = chunk.getData(PLACED).falling(SiegeData.cell(pos), key(state));
        if (!carried.isEmpty()) entity.getPersistentData().putString(FALLING, carried);
    }

    public static void landed(FallingBlockEntity entity, BlockPos pos, BlockState state) {
        if (!(entity.level() instanceof ServerLevel world) || world.dimension() != Level.OVERWORLD) return;
        var block = entity.getPersistentData().getString(FALLING);
        if (!block.equals(key(state))) return;
        var chunk = world.getChunkAt(pos);
        chunk.getData(PLACED).landed(SiegeData.cell(pos), block, key(world.getBlockState(pos)));
        chunk.setUnsaved(true);
    }

    static void loseBase(ServerLevel level, Cell center, BaseAssets assets) {
        var world = new Demolition(level);
        int radius = Siege.BASE_RADIUS;
        for (int x = (center.x() - radius) >> 4; x <= (center.x() + radius) >> 4; x++) {
            for (int z = (center.z() - radius) >> 4; z <= (center.z() + radius) >> 4; z++) {
                var chunk = level.getChunk(x, z);
                if (chunk.hasData(PLACED)) chunk.getData(PLACED).demolish(center, world);
            }
        }
        assets.removeWorks(part -> {
            var pos = SiegeData.pos(part);
            var chunk = level.getChunkAt(pos);
            var actual = key(level.getBlockState(pos));
            if (marked(chunk, part, actual)) return null;
            return actual;
        }, part -> {
            world.discardStorage(part);
            world.removeWithoutDrops(part);
        });
        var bounds = new AABB(SiegeData.pos(center)).inflate(radius + 1);
        for (var item : level.getEntitiesOfClass(ItemEntity.class, bounds)) {
            if (Construction.inside(center, Siege.Dimension.OVERWORLD, item.getX(), item.getY(), item.getZ())) item.discard();
        }
    }

    record Demolition(Level level) implements Construction.Demolition {
        @Override
        public String block(Cell part) {
            var pos = SiegeData.pos(part);
            if (level.getBlockEntity(pos) instanceof PistonMovingBlockEntity moving) return key(moving.getMovedState());
            return key(level.getBlockState(pos));
        }

        @Override
        public Cell chestPartner(Cell part) {
            var pos = SiegeData.pos(part);
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return null;
            return SiegeData.cell(pos.relative(ChestBlock.getConnectedDirection(state)));
        }

        @Override
        public void makeSingle(Cell part) {
            var pos = SiegeData.pos(part);
            level.setBlock(pos, level.getBlockState(pos).setValue(ChestBlock.TYPE, ChestType.SINGLE), REMOVE_FLAGS);
        }

        @Override
        public Cell extendedHead(Cell part) {
            var pos = SiegeData.pos(part);
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof PistonBaseBlock) || !state.getValue(PistonBaseBlock.EXTENDED)) return null;
            var facing = state.getValue(PistonBaseBlock.FACING);
            var type = state.is(Blocks.STICKY_PISTON) ? PistonType.STICKY : PistonType.DEFAULT;
            var front = pos.relative(facing);
            var head = level.getBlockState(front);
            if (level.getBlockEntity(front) instanceof PistonMovingBlockEntity moving && moving.isSourcePiston()) {
                head = moving.getMovedState();
            }
            return head.is(Blocks.PISTON_HEAD) && head.getValue(PistonHeadBlock.FACING) == facing
                    && head.getValue(PistonHeadBlock.TYPE) == type ? SiegeData.cell(front) : null;
        }

        @Override
        public void discardStorage(Cell part) {
            var pos = SiegeData.pos(part);
            var entity = level.getBlockEntity(pos);
            if (entity == null) return;
            // Clear ordinary menus' backing lists. Other block entities (e.g. jukeboxes)
            // are discarded whole: invoking their item removal can emit neighbor updates.
            if (entity instanceof BaseContainerBlockEntity ownSlots) ownSlots.clearContent();
            // Level.removeBlockEntity also notifies comparators, even with REMOVE_FLAGS.
            level.getChunkAt(pos).removeBlockEntity(pos);
        }

        @Override
        public void removeWithoutDrops(Cell part) {
            remove(level, SiegeData.pos(part));
        }
    }

    static void remove(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        level.setBlock(pos, state.getFluidState().createLegacyBlock(), REMOVE_FLAGS);
    }
}
