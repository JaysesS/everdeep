package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Weapon;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.IItemHandler;

/** Insertion only. The adjacent hopper owns the source stack, redstone check and transfer cooldown. */
public record TurretHopper(ServerLevel level, BlockPos pos, Direction side) implements IItemHandler {
    public static void register(RegisterCapabilitiesEvent event, WeaponBlock turret) {
        event.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, entity, side) ->
                level instanceof ServerLevel server && level.dimension() == Level.OVERWORLD
                        && supplies(pos, side, source -> output(server, source))
                        ? new TurretHopper(server, pos.immutable(), side) : null, turret);
    }

    static boolean supplies(BlockPos pos, Direction side, Function<BlockPos, Direction> output) {
        // Even a handler that refuses every stack suppresses vanilla dropper and loose-item fallback.
        return side != null && side != Direction.DOWN && output.apply(pos.relative(side)) == side.getOpposite();
    }

    private static Direction output(ServerLevel level, BlockPos source) {
        if (!level.isLoaded(source)) return null;
        var state = level.getBlockState(source);
        return state.is(Blocks.HOPPER) ? output(state.getValue(HopperBlock.FACING), state.getValue(HopperBlock.ENABLED)) : null;
    }

    static Direction output(Direction facing, boolean enabled) {
        return enabled ? facing : null;
    }

    private boolean connected() {
        return level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof WeaponBlock block
                && block.kind() == Weapon.Kind.TURRET && supplies(pos, side, source -> output(level, source));
    }

    @Override public int getSlots() { return 1; }

    @Override public int getSlotLimit(int slot) { return Weapon.CAPACITY; }

    @Override public ItemStack getStackInSlot(int slot) {
        if (slot != 0 || !connected()) return ItemStack.EMPTY;
        var data = SiegeData.get(level.getServer());
        if (!data.readable()) return ItemStack.EMPTY;
        var gun = data.siege().weaponAt(SiegeData.cell(pos)).orElse(null);
        return gun == null || gun.kind() != Weapon.Kind.TURRET || gun.ammo() == 0
                ? ItemStack.EMPTY : new ItemStack(Items.ARROW, gun.ammo());
    }

    @Override public boolean isItemValid(int slot, ItemStack stack) {
        return Offer.from(slot, stack).valid();
    }

    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (!connected()) return stack;
        int left = Offer.from(slot, stack).remainder(SiegeData.get(level.getServer()), SiegeData.cell(pos), simulate);
        if (left == stack.getCount()) return stack;
        return left == 0 ? ItemStack.EMPTY : stack.copyWithCount(left);
    }

    record Offer(int slot, boolean arrow, boolean unchanged, int count) {
        static Offer from(int slot, ItemStack stack) {
            return new Offer(slot, stack.is(Items.ARROW), stack.isComponentsPatchEmpty(), stack.getCount());
        }

        boolean valid() { return slot == 0 && arrow && unchanged; }

        int remainder(SiegeData data, Cell pos, boolean simulate) {
            if (!valid() || !data.readable()) return count;
            int accepted = data.siege().feedArrows(pos, count, simulate);
            if (!simulate && accepted > 0) data.setDirty();
            return count - accepted;
        }
    }

    @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
        return ItemStack.EMPTY;
    }
}
