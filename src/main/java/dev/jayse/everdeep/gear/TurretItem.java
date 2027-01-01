package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.server.SiegeData;
import dev.jayse.everdeep.server.SiegePause;
import dev.jayse.everdeep.server.SiegePlayers;
import dev.jayse.everdeep.siege.Turret;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class TurretItem extends GearBlockItem {
    public TurretItem(Block block, Properties properties) { super(block, properties); }

    @Override
    protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        if (!(context.getPlayer() instanceof ServerPlayer player) || SiegePause.restricted(player)
                || player.level() != context.getLevel()) return false;
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            SiegePlayers.unsupported(player);
            return false;
        }
        var pos = SiegeData.cell(context.getClickedPos());
        var rarity = GearItem.rarity(context.getItemInHand());
        boolean placed = data.siege().installTurret(SiegePlayers.member(player), pos, rarity,
                player.level().getGameTime(), () -> super.placeBlock(context, state));
        if (placed) data.setDirty();
        else player.sendSystemMessage(Component.translatable("everdeep.turret.base_only"));
        return placed;
    }

    public static Component stats(Turret turret) {
        return Component.translatable("everdeep.turret.stats", turret.range(), turret.interval() / 20.0);
    }

    public static Component ammo(Turret turret) {
        return Component.translatable("everdeep.turret.ammo", turret.arrows(), Turret.CAPACITY);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var rarity = GearItem.rarity(stack);
        lines.add(GearItem.rarityName(rarity));
        lines.add(stats(new Turret(rarity, 0, 0, 0)));
        lines.add(Component.translatable("everdeep.turret.use"));
        GearItem.upgradeHint(rarity, lines);
    }
}
