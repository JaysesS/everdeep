package dev.jayse.everdeep.core;

import dev.jayse.everdeep.server.SiegeData;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;

public final class CoreItem extends Item {
    private final Supplier<CoreBlock> block;

    public CoreItem(Properties properties, Supplier<CoreBlock> block) {
        super(properties);
        this.block = block;
    }

    public static Siege.Target preview(ItemStack stack, Player player) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!tag.hasUUID("builder") || !tag.getUUID("builder").equals(player.getUUID())) return null;
        if (!tag.contains("clicked")) return null;
        return new Siege.Target(SiegeData.cell(BlockPos.of(tag.getLong("center"))),
                SiegeData.cell(BlockPos.of(tag.getLong("clicked"))));
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(context.getPlayer() instanceof ServerPlayer player)) return InteractionResult.FAIL;
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            data.showStatus(player);
            return InteractionResult.FAIL;
        }
        var center = context.getClickedPos().relative(context.getClickedFace());
        var target = new Siege.Target(SiegeData.cell(center), SiegeData.cell(context.getClickedPos()));
        var result = data.siege().placeCore(target, dimension(player.level()), player.isShiftKeyDown(),
                preview(stack, player), new Site(player, stack, block.get()),
                SiegeData.participants(player.server));
        if (result == Siege.Placement.PLACED) {
            data.setDirty();
            player.server.getPlayerList().getPlayers().forEach(data::showStatus);
        } else {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                if (result == Siege.Placement.PREVIEW) {
                    tag.putLong("center", center.asLong());
                    tag.putLong("clicked", context.getClickedPos().asLong());
                    tag.putUUID("builder", player.getUUID());
                } else {
                    tag.remove("center");
                    tag.remove("clicked");
                    tag.remove("builder");
                }
            });
            player.displayClientMessage(Component.translatable(
                    "everdeep.core." + result.name().toLowerCase(Locale.ROOT), Siege.BASE_RADIUS), true);
        }
        return InteractionResult.CONSUME;
    }

    private static Siege.Dimension dimension(Level level) {
        if (level.dimension() == Level.OVERWORLD) return Siege.Dimension.OVERWORLD;
        if (level.dimension() == Level.NETHER) return Siege.Dimension.NETHER;
        if (level.dimension() == Level.END) return Siege.Dimension.END;
        if (level.dimension().location().toString().equals("everdeep:mining")) return Siege.Dimension.MINING;
        return Siege.Dimension.OTHER;
    }

    private record Site(ServerPlayer player, ItemStack stack, CoreBlock block) implements Siege.Site {
        @Override
        public boolean freeAndSupported(Cell part) {
            var level = player.serverLevel();
            var pos = SiegeData.pos(part);
            return level.isInWorldBounds(pos) && level.mayInteract(player, pos)
                    && level.isEmptyBlock(pos)
                    && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                    && level.isUnobstructed(null, Shapes.create(new AABB(pos)));
        }

        @Override
        public boolean install(List<Cell> parts) {
            if (stack.isEmpty()) return false;
            var level = player.serverLevel();
            var placed = new ArrayList<BlockPos>();
            var state = block.defaultBlockState();
            for (Cell part : parts) {
                var pos = SiegeData.pos(part);
                if (!level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) {
                    for (var previous : placed) level.removeBlock(previous, false);
                    return false;
                }
                placed.add(pos);
            }
            stack.shrink(1);
            for (var pos : placed) level.updateNeighborsAt(pos, state.getBlock());
            return true;
        }
    }
}
