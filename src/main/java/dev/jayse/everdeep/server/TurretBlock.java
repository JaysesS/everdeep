package dev.jayse.everdeep.server;

import dev.jayse.everdeep.gear.GearItem;
import dev.jayse.everdeep.gear.TurretItem;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Turret;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemHandlerHelper;

public final class TurretBlock extends Block {
    private static final VoxelShape SHAPE = Shapes.or(box(1, 0, 1, 15, 4, 15),
            box(4, 4, 5, 12, 10, 11), box(0, 10, 3, 16, 13, 7), box(6, 10, 1, 10, 14, 15));

    public TurretBlock(Properties properties) { super(properties); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.dimension() != Level.OVERWORLD) return ItemInteractionResult.FAIL;
        if (player instanceof ServerPlayer defender && defender.isAlive() && !defender.isSpectator()
                && !SiegePause.restricted(defender) && hand == InteractionHand.MAIN_HAND) {
            var data = SiegeData.get(defender.server);
            if (!data.readable()) {
                SiegePlayers.unsupported(defender);
                return ItemInteractionResult.FAIL;
            }
            var siege = data.siege();
            var cell = SiegeData.cell(pos);
            if (load(siege, cell, SiegePlayers.member(defender), hand,
                    source -> player.getItemInHand(source).is(Items.ARROW) ? player.getItemInHand(source).getCount() : 0,
                    (source, count) -> player.getItemInHand(source).consume(count, player))) data.setDirty();
            siege.turretAt(cell).ifPresent(gun -> defender.sendSystemMessage(Component.empty()
                    .append(GearItem.rarityName(gun.rarity())).append(" · ").append(TurretItem.ammo(gun))
                    .append(" · ").append(TurretItem.stats(gun))));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    static boolean load(Siege siege, Cell cell, Participant player, InteractionHand hand,
                        ToIntFunction<InteractionHand> arrows, ObjIntConsumer<InteractionHand> consume) {
        if (hand != InteractionHand.MAIN_HAND) return false;
        int offered = arrows.applyAsInt(hand);
        if (offered == 0) {
            hand = InteractionHand.OFF_HAND;
            offered = arrows.applyAsInt(hand);
        }
        int accepted = siege.loadTurret(player, cell, offered);
        if (accepted == 0) return false;
        consume.accept(hand, accepted);
        return true;
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean harvest, FluidState fluid) {
        if (level.isClientSide || level.dimension() != Level.OVERWORLD) {
            return super.onDestroyedByPlayer(state, level, pos, player, harvest, fluid);
        }
        if (!(player instanceof ServerPlayer defender) || !player.isAlive() || player.isSpectator()
                || SiegePause.restricted(defender)) return false;
        var data = SiegeData.get(defender.server);
        if (!data.readable() || !level.getBlockState(pos).is(this)) return false;
        var cell = SiegeData.cell(pos);
        if (data.siege().turretAt(cell).isEmpty()) {
            return super.onDestroyedByPlayer(state, level, pos, player, harvest, fluid);
        }
        var salvage = data.siege().dismantleTurret(SiegePlayers.member(defender), cell, player.isCreative(),
                () -> super.onDestroyedByPlayer(state, level, pos, player, harvest, fluid));
        if (salvage.isEmpty()) return false;
        data.setDirty();
        salvage.get().item().ifPresent(rarity -> {
            var packed = new ItemStack(asItem());
            ((TurretItem) asItem()).setRarity(packed, rarity);
            ItemHandlerHelper.giveItemToPlayer(defender, packed);
        });
        spill(level, pos, salvage.get());
        return true;
    }

    private static void spill(Level level, BlockPos pos, Turret.Salvage salvage) {
        if (salvage.arrows() > 0) popResource(level, pos, new ItemStack(Items.ARROW, salvage.arrows()));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (replacement.is(this) || !(level instanceof ServerLevel world) || level.dimension() != Level.OVERWORLD) return;
        var data = SiegeData.get(world.getServer());
        if (data.readable()) data.siege().removeTurret(SiegeData.cell(pos)).ifPresent(salvage -> {
            data.setDirty();
            spill(world, pos, salvage);
        });
    }
}
