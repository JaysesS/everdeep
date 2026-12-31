package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.gear.BagPickup;
import dev.jayse.everdeep.gear.JetpackItem;
import dev.jayse.everdeep.network.JetpackPackets;
import dev.jayse.everdeep.siege.Jetpack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public record JetpackPilot(ServerPlayer player) implements JetpackFlight.Pilot<ItemStack> {
    @Override public ItemStack equipped() {
        var chest = player.getItemBySlot(EquipmentSlot.CHEST);
        return chest.getItem() instanceof JetpackItem ? chest : null;
    }

    @Override public boolean available() {
        return !player.isChangingDimension() && !player.isRemoved() && player.isAlive()
                && !player.isPassenger() && !player.isSleeping() && !player.isSpectator() && !player.getAbilities().flying
                && SiegeData.get(player.server).readable() && !SiegePause.restricted(player)
                && player.server.tickRateManager().runsNormally();
    }

    @Override public boolean airborne() { return JetpackItem.airborne(player); }
    @Override public Siege siege() { return SiegeData.get(player.server).siege(); }
    @Override public Participant member() { return SiegePlayers.member(player); }
    @Override public Jetpack read(ItemStack pack) { return JetpackItem.read(pack); }

    @Override public double rise(ItemStack chest, Jetpack.Thrust step) {
        BagPickup.giveAndSync(player, () -> {
            chest.set(Everdeep.JETPACK_SPENT.get(), step.pack().spent());
            return true;
        });
        double before = player.getY();
        player.setDeltaMovement(horizontal(player.getDeltaMovement()));
        player.move(MoverType.PLAYER, new Vec3(0, step.rise(), 0));
        if (player.getY() > before) player.resetFallDistance();
        player.serverLevel().getChunkSource().move(player);
        return player.getY();
    }

    @Override public void send(JetpackPackets.Height height) {
        PacketDistributor.sendToPlayer(player, height);
    }

    static Vec3 horizontal(Vec3 velocity) {
        return new Vec3(velocity.x, 0, velocity.z);
    }
}
