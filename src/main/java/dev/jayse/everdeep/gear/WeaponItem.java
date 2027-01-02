package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.server.SiegeData;
import dev.jayse.everdeep.server.SiegePause;
import dev.jayse.everdeep.server.SiegePlayers;
import dev.jayse.everdeep.server.WeaponBlock;
import dev.jayse.everdeep.siege.Weapon;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class WeaponItem extends GearBlockItem {
    private final Weapon.Kind kind;

    public WeaponItem(WeaponBlock block, Properties properties) {
        super(block, properties);
        this.kind = block.kind();
    }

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
        if (context.getLevel().dimension() == Level.OVERWORLD
                && !(context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof WeaponBlock)
                && data.siege().discardUnmatchedWeapon(pos, null)) data.setDirty();
        var rarity = GearItem.rarity(context.getItemInHand());
        boolean placed = data.siege().installWeapon(SiegePlayers.member(player), pos, kind, rarity,
                player.level().getGameTime(), () -> super.placeBlock(context, state));
        if (placed) data.setDirty();
        else player.sendSystemMessage(Component.translatable(key("base_only")));
        return placed;
    }

    private String key(String suffix) {
        return switch (kind) {
            case TURRET -> "everdeep.turret." + suffix;
            case LAUNCHER -> "everdeep.launcher." + suffix;
            case PUSHER -> "everdeep.pusher." + suffix;
        };
    }

    public static Component stats(Weapon weapon) {
        return stats(weapon, weapon.range());
    }

    public static Component stats(Weapon weapon, int range) {
        if (weapon.kind() == Weapon.Kind.PUSHER) {
            return Component.translatable("everdeep.pusher.stats", weapon.pushDistance(), weapon.interval() / 20.0);
        }
        return Component.translatable("everdeep.turret.stats", range, weapon.interval() / 20.0);
    }

    public static Component inventoryStats(Weapon weapon) {
        if (weapon.kind() != Weapon.Kind.TURRET) return stats(weapon);
        return Component.translatable("everdeep.turret.ranges", weapon.range(), weapon.range(true),
                weapon.interval() / 20.0);
    }

    public static Component ammo(Weapon weapon) {
        return ammo(weapon.kind(), weapon.ammo());
    }

    public static Component ammo(Weapon.Kind kind, int count) {
        return Component.translatable(kind == Weapon.Kind.TURRET ? "everdeep.turret.ammo" : "everdeep.launcher.ammo",
                count, Weapon.CAPACITY);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var rarity = GearItem.rarity(stack);
        lines.add(GearItem.rarityName(rarity));
        lines.add(inventoryStats(new Weapon(kind, rarity, 0, 0, 0)));
        lines.add(Component.translatable(key("use")));
        GearItem.upgradeHint(rarity, lines);
    }
}
