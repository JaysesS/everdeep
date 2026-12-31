package dev.jayse.everdeep.server;

import dev.jayse.everdeep.gear.BagPickup;
import dev.jayse.everdeep.gear.JetpackItem;
import dev.jayse.everdeep.network.JetpackPackets;
import dev.jayse.everdeep.siege.Jetpack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public record JetpackPilot(ServerPlayer player) implements JetpackFlight.Pilot<ItemStack> {
    @Override public ItemStack equipped() {
        var chest = player.getItemBySlot(EquipmentSlot.CHEST);
        return chest.getItem() instanceof JetpackItem ? chest : null;
    }

    @Override public boolean available() {
        return !player.wonGame && !player.isChangingDimension() && !player.isRemoved() && player.isAlive()
                && !player.isPassenger() && !player.isSleeping() && !player.isSpectator() && !player.getAbilities().flying
                && SiegeData.get(player.server).readable() && !SiegePause.restricted(player)
                && player.server.tickRateManager().runsNormally();
    }

    @Override public boolean airborne() { return JetpackItem.airborne(player); }
    @Override public Siege siege() { return SiegeData.get(player.server).siege(); }
    @Override public Participant member() { return SiegePlayers.member(player); }
    @Override public Jetpack read(ItemStack pack) { return JetpackItem.read(pack); }

    @Override public boolean supported() {
        if (!player.onGround()) return false;
        // Same contact area as Entity.checkSupportingBlock, without its fallback to the previous position.
        var box = player.getBoundingBox();
        var feet = new AABB(box.minX, box.minY - 1.0E-6, box.minZ, box.maxX, box.minY, box.maxZ);
        return player.serverLevel().findSupportingBlock(player, feet).isPresent();
    }

    @Override public boolean transferring() {
        return player.portalProcess != null && player.portalProcess.isInsidePortalThisTick()
                || SiegeData.get(player.server).gateRequests.containsKey(player.getUUID());
    }

    @Override public void save(ItemStack chest, Jetpack state) {
        BagPickup.giveAndSync(player, () -> {
            JetpackItem.save(chest, state);
            return true;
        });
        // Menus such as a chest or bag do not broadcast the armor slots.
        if (!player.isCreative() && player.containerMenu != player.inventoryMenu) {
            int slot = Inventory.INVENTORY_SIZE + EquipmentSlot.CHEST.getIndex();
            player.connection.send(new ClientboundContainerSetSlotPacket(
                    ClientboundContainerSetSlotPacket.PLAYER_INVENTORY, 0, slot, chest));
        }
    }

    @Override public double rise(double step) {
        double before = player.getY();
        player.setDeltaMovement(horizontal(player.getDeltaMovement()));
        player.move(MoverType.PLAYER, new Vec3(0, step, 0));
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
