package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Weapon;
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
                level instanceof ServerLevel server && level.dimension() == Level.OVERWORLD && side != null
                        ? new TurretHopper(server, pos.immutable(), side) : null, turret);
    }

    private boolean installed() {
        return level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof WeaponBlock block
                && block.kind() == Weapon.Kind.TURRET;
    }

    private boolean connected() {
        var source = pos.relative(side);
        if (!installed() || !level.isLoaded(source)) return false;
        var state = level.getBlockState(source);
        return state.is(Blocks.HOPPER) && connected(side, state.getValue(HopperBlock.FACING), state.getValue(HopperBlock.ENABLED));
    }

    static boolean connected(Direction side, Direction output, boolean enabled) {
        return enabled && output == side.getOpposite();
    }

    @Override public int getSlots() { return 1; }

    @Override public int getSlotLimit(int slot) { return Weapon.CAPACITY; }

    @Override public ItemStack getStackInSlot(int slot) {
        if (slot != 0 || !installed()) return ItemStack.EMPTY;
        var data = SiegeData.get(level.getServer());
        if (!data.readable()) return ItemStack.EMPTY;
        var gun = data.siege().weaponAt(SiegeData.cell(pos)).orElse(null);
        return gun == null || gun.kind() != Weapon.Kind.TURRET || gun.ammo() == 0
                ? ItemStack.EMPTY : new ItemStack(Items.ARROW, gun.ammo());
    }

    @Override public boolean isItemValid(int slot, ItemStack stack) {
        return slot == 0 && stack.is(Items.ARROW) && stack.isComponentsPatchEmpty();
    }

    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (!connected()) return stack;
        int accepted = insert(SiegeData.get(level.getServer()), SiegeData.cell(pos),
                isItemValid(slot, stack), stack.getCount(), simulate);
        if (accepted == 0) return stack;
        return accepted == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - accepted);
    }

    static int insert(SiegeData data, Cell pos, boolean ordinaryArrow, int offered, boolean simulate) {
        if (!ordinaryArrow || !data.readable()) return 0;
        int accepted = data.siege().feedArrows(pos, offered, simulate);
        if (!simulate && accepted > 0) data.setDirty();
        return accepted;
    }

    @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
        return ItemStack.EMPTY;
    }
}
