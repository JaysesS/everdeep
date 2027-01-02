package dev.jayse.everdeep.server;

import dev.jayse.everdeep.gear.GearItem;
import dev.jayse.everdeep.gear.WeaponItem;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Research;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Weapon;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemHandlerHelper;

public class WeaponBlock extends Block {
    private static final VoxelShape TURRET = Shapes.or(box(1, 0, 1, 15, 4, 15),
            box(4, 4, 5, 12, 10, 11), box(0, 10, 3, 16, 13, 7), box(6, 10, 1, 10, 14, 15));
    private static final VoxelShape LAUNCHER = Shapes.or(box(1, 0, 1, 15, 4, 15),
            box(2, 4, 3, 14, 11, 13), box(4, 8, 0, 12, 16, 14));
    private final Weapon.Kind kind;

    public WeaponBlock(Weapon.Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public Weapon.Kind kind() { return kind; }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        super.onPlace(state, level, pos, previous, moved);
        if (kind == Weapon.Kind.TURRET && !previous.is(this)) level.invalidateCapabilities(pos);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        // Hopper redstone changes use UPDATE_CLIENTS, which still propagates shape updates.
        if (kind == Weapon.Kind.TURRET && direction != Direction.DOWN && level instanceof ServerLevel world) {
            world.invalidateCapabilities(pos);
        }
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    private static Item ammunition(Weapon.Kind kind) {
        return kind == Weapon.Kind.TURRET ? Items.ARROW : Items.COBBLESTONE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return kind == Weapon.Kind.TURRET ? TURRET : LAUNCHER;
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
            if (siege.discardUnmatchedWeapon(cell, kind)) data.setDirty();
            var member = SiegePlayers.member(defender);
            if (kind == Weapon.Kind.TURRET && changePriority(siege, cell, member, player.isSecondaryUseActive(),
                    player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) data.setDirty();
            if (load(siege, cell, kind, member, hand,
                    source -> player.getItemInHand(source).is(ammunition(kind)) ? player.getItemInHand(source).getCount() : 0,
                    (source, count) -> player.getItemInHand(source).consume(count, player))) data.setDirty();
            siege.weaponAt(cell).ifPresent(gun -> {
                var details = Component.empty().append(GearItem.rarityName(gun.rarity()));
                if (kind != Weapon.Kind.PUSHER) details.append(" · ").append(WeaponItem.ammo(gun));
                defender.sendSystemMessage(details.append(" · ").append(WeaponItem.stats(gun, siege.weaponRange(gun))));
                if (kind == Weapon.Kind.TURRET) defender.sendSystemMessage(priority(siege, gun));
            });
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    static boolean changePriority(Siege siege, Cell cell, Participant player, boolean crouching, boolean emptyHands) {
        if (!crouching || !emptyHands) return false;
        var gun = siege.weaponAt(cell).orElse(null);
        return gun != null && siege.setBossPriority(player, cell, !gun.bossFirst());
    }

    static Component priority(Siege siege, Weapon gun) {
        if (!siege.research().learned().contains(Research.Technology.GUIDANCE)) {
            return Component.translatable("everdeep.turret.locked");
        }
        return Component.translatable(gun.bossFirst() ? "everdeep.turret.boss" : "everdeep.turret.nearest");
    }

    static boolean load(Siege siege, Cell cell, Weapon.Kind kind, Participant player, InteractionHand hand,
                        ToIntFunction<InteractionHand> ammo, ObjIntConsumer<InteractionHand> consume) {
        if (kind == Weapon.Kind.PUSHER || hand != InteractionHand.MAIN_HAND) return false;
        int offered = ammo.applyAsInt(hand);
        if (offered == 0) {
            hand = InteractionHand.OFF_HAND;
            offered = ammo.applyAsInt(hand);
        }
        int accepted = siege.loadWeapon(player, cell, kind, offered);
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
        if (data.siege().discardUnmatchedWeapon(cell, kind)) data.setDirty();
        if (data.siege().weaponAt(cell).isEmpty()) {
            return super.onDestroyedByPlayer(state, level, pos, player, harvest, fluid);
        }
        var salvage = data.siege().dismantleWeapon(SiegePlayers.member(defender), cell, kind, player.isCreative(),
                () -> super.onDestroyedByPlayer(state, level, pos, player, harvest, fluid));
        if (salvage.isEmpty()) return false;
        data.setDirty();
        salvage.get().item().ifPresent(rarity -> {
            var packed = new ItemStack(asItem());
            ((WeaponItem) asItem()).setRarity(packed, rarity);
            ItemHandlerHelper.giveItemToPlayer(defender, packed);
        });
        spill(level, pos, salvage.get());
        return true;
    }

    private static void spill(Level level, BlockPos pos, Weapon.Salvage salvage) {
        if (salvage.ammo() > 0) popResource(level, pos, new ItemStack(ammunition(salvage.kind()), salvage.ammo()));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (replacement.is(this) || !(level instanceof ServerLevel world) || level.dimension() != Level.OVERWORLD) return;
        if (kind == Weapon.Kind.TURRET) level.invalidateCapabilities(pos);
        var data = SiegeData.get(world.getServer());
        if (!data.readable()) return;
        var cell = SiegeData.cell(pos);
        data.siege().removeWeapon(cell, kind).ifPresent(salvage -> spill(world, pos, salvage));
        data.setDirty();
    }
}
