package dev.jayse.everdeep.server;

import dev.jayse.everdeep.gear.AutoDrillItem;
import dev.jayse.everdeep.gear.BagPickup;
import dev.jayse.everdeep.gear.GearItem;
import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.HandDrill;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.items.ItemHandlerHelper;

public final class AutoDrillBlock extends Block {
    public AutoDrillBlock(Properties properties) { super(properties); }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.dimension() != MiningGate.WORLD) return ItemInteractionResult.FAIL;
        if (player instanceof ServerPlayer miner && miner.isAlive() && !miner.isSpectator()
                && !SiegePause.restricted(miner)) {
            var data = SiegeData.get(miner.server);
            if (!data.readable()) {
                SiegePlayers.unsupported(miner);
                return ItemInteractionResult.FAIL;
            }
            var siege = data.siege();
            var cell = SiegeData.cell(pos);
            if (refuel(siege, cell, hand,
                    source -> miner.getItemInHand(source).is(Items.COAL) ? miner.getItemInHand(source).getCount() : 0,
                    (source, count) -> miner.getItemInHand(source).consume(count, miner))) data.setDirty();
            if (hand == InteractionHand.MAIN_HAND) siege.drillAt(cell).ifPresent(drill -> {
                miner.sendSystemMessage(Component.empty().append(GearItem.rarityName(drill.rarity()))
                        .append(" · ").append(AutoDrillItem.speed(drill)));
                miner.sendSystemMessage(AutoDrillItem.status(drill));
                if (siege.view().isEmpty()) miner.sendSystemMessage(Component.translatable("everdeep.auto_drill.no_core"));
            });
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    static boolean refuel(Siege siege, Cell cell, InteractionHand hand, ToIntFunction<InteractionHand> coal,
                          ObjIntConsumer<InteractionHand> consume) {
        // A stale client may have sent both hands for the same click.
        if (hand != InteractionHand.MAIN_HAND) return false;
        int offered = coal.applyAsInt(hand);
        if (offered == 0) {
            hand = InteractionHand.OFF_HAND;
            offered = coal.applyAsInt(hand);
        }
        int accepted = siege.fuelDrill(cell, offered);
        if (accepted == 0) return false;
        consume.accept(hand, accepted);
        return true;
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean harvest, FluidState fluid) {
        if (level.isClientSide || level.dimension() != MiningGate.WORLD) {
            return super.onDestroyedByPlayer(state, level, pos, player, harvest, fluid);
        }
        if (!(player instanceof ServerPlayer miner) || !miner.isAlive() || miner.isSpectator()
                || SiegePause.restricted(miner)) return false;
        var data = SiegeData.get(miner.server);
        if (!data.readable() || !level.getBlockState(pos).is(this)) return false;
        var siege = data.siege();
        var cell = SiegeData.cell(pos);
        if (siege.drillAt(cell).isEmpty()) {
            return super.onDestroyedByPlayer(state, level, pos, player, harvest, fluid);
        }
        var returned = siege.dismantleDrill(cell,
                () -> super.onDestroyedByPlayer(state, level, pos, player, harvest, fluid));
        if (returned.isEmpty()) return false;
        data.setDirty();
        var packed = returned.get();
        return BagPickup.giveAndSync(miner, () -> {
            ItemHandlerHelper.giveItemToPlayer(miner, ((AutoDrillItem) asItem()).recovered(packed));
            packed.returnCoal(count -> ItemHandlerHelper.giveItemToPlayer(miner, new ItemStack(Items.COAL, count)));
            return true;
        });
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (replacement.is(this) || !(level instanceof ServerLevel mine) || level.dimension() != MiningGate.WORLD) return;
        var data = SiegeData.get(mine.getServer());
        if (data.readable() && data.siege().removeDrill(SiegeData.cell(pos))) data.setDirty();
    }

    static void tick(MinecraftServer server, SiegeData data, List<Participant> online) {
        var siege = data.siege();
        var machines = siege.installedDrills();
        if (machines.isEmpty() || siege.expeditions().changing()) return;
        var mine = server.getLevel(MiningGate.WORLD);
        if (mine == null) return;
        for (var cell : machines) {
            var pos = SiegeData.pos(cell);
            if (!loaded(mine, pos) || !(mine.getBlockState(pos).getBlock() instanceof AutoDrillBlock)) continue;
            if (siege.runDrill(cell, new Ground(mine, pos), online)) data.setDirty();
        }
    }

    private static boolean loaded(ServerLevel mine, BlockPos pos) {
        return mine.isInWorldBounds(pos) && mine.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    private record Ground(ServerLevel mine, BlockPos machine) implements AutoDrill.Ground {
        @Override public boolean loaded(Cell first, Cell last) {
            for (int x = first.x() >> 4; x <= last.x() >> 4; x++) {
                for (int z = first.z() >> 4; z <= last.z() >> 4; z++) {
                    if (mine.getChunkSource().getChunkNow(x, z) == null) return false;
                }
            }
            return true;
        }

        @Override public AutoDrill.Target target(Cell part) {
            var pos = SiegeData.pos(part);
            if (!mine.isInWorldBounds(pos) || !mine.getWorldBorder().isWithinBounds(pos)) return AutoDrill.Surface.BARRIER;
            if (!AutoDrillBlock.loaded(mine, pos) || !(mine.getBlockState(machine).getBlock() instanceof AutoDrillBlock)) {
                return AutoDrill.Surface.UNLOADED;
            }
            var state = mine.getBlockState(pos);
            if (state.isAir()) return AutoDrill.Surface.AIR;
            if (!state.getFluidState().isEmpty() || state.hasBlockEntity() || state.getBlock() instanceof MiningGate
                    || state.getBlock() instanceof AutoDrillBlock) return AutoDrill.Surface.BARRIER;
            float hardness = state.getDestroySpeed(mine, pos);
            if (hardness < 0) return AutoDrill.Surface.BARRIER;
            if (!state.requiresCorrectToolForDrops() || new ItemStack(Items.IRON_PICKAXE).isCorrectToolForDrops(state)) {
                return new AutoDrill.Rock(hardness, HandDrill.Level.IRON);
            }
            if (new ItemStack(Items.DIAMOND_PICKAXE).isCorrectToolForDrops(state)) {
                return new AutoDrill.Rock(hardness, HandDrill.Level.DIAMOND);
            }
            return AutoDrill.Surface.BARRIER;
        }

        @Override public Optional<Map<String, Integer>> mine(Cell part, HandDrill.Level tool) {
            var pos = SiegeData.pos(part);
            var state = mine.getBlockState(pos);
            var pick = new ItemStack(tool == HandDrill.Level.IRON ? Items.IRON_PICKAXE : Items.DIAMOND_PICKAXE);
            var drops = Block.getDrops(state, mine, pos, null, null, pick);
            var items = new HashMap<String, Integer>();
            for (var stack : drops) {
                if (!stack.isEmpty()) items.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                        stack.getCount(), Integer::sum);
            }
            if (mine.getBlockState(pos) != state || !mine.destroyBlock(pos, false)) return Optional.empty();
            return Optional.of(items);
        }
    }
}
