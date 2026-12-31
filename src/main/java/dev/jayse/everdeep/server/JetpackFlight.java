package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.gear.BagPickup;
import dev.jayse.everdeep.gear.JetpackItem;
import dev.jayse.everdeep.network.JetpackPackets;
import dev.jayse.everdeep.siege.Jetpack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.Optional;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

// One per connection. Only the server tick can spend charge or change the height.
public final class JetpackFlight {
    public interface Controls {
        void everdeep$jetpackInput(boolean held);
        void everdeep$jetpackReceipt(JetpackPackets.Receipt receipt);
    }

    private int heldTicks;
    private boolean lifting;
    private long sequence;
    private int awaitingTicks;
    private ItemStack requested;

    public void input(ServerPlayer player, boolean held) {
        var chest = player.getItemBySlot(EquipmentSlot.CHEST);
        requested = held && chest.getItem() instanceof JetpackItem ? chest : null;
        input(requested != null);
    }

    void input(boolean held) {
        heldTicks = held ? 4 : 0;
    }

    JetpackPackets.Height height(double y) {
        awaitingTicks = 20;
        return new JetpackPackets.Height(y, ++sequence);
    }

    public void received(JetpackPackets.Receipt receipt) {
        if (receipt.sequence() == sequence) awaitingTicks = 0;
    }

    public void tick(ServerPlayer player, boolean teleporting) {
        if (awaitingTicks > 0) awaitingTicks--;
        if (heldTicks == 0 && !lifting) return;
        if (teleporting || player.isChangingDimension() || player.isRemoved() || !player.isAlive()
                || player.isPassenger() || player.isSleeping() || player.isSpectator() || player.getAbilities().flying) {
            cancel();
            return;
        }
        var data = SiegeData.get(player.server);
        var chest = player.getItemBySlot(EquipmentSlot.CHEST);
        var pack = chest == requested && chest.getItem() instanceof JetpackItem ? JetpackItem.read(chest) : null;
        boolean airborne = JetpackItem.airborne(player);
        if (!data.readable() || SiegePause.restricted(player) || !player.server.tickRateManager().runsNormally()) {
            cancel();
        } else {
            var step = step(data.siege(), SiegePlayers.member(player), pack, airborne);
            if (step.isPresent()) {
                rise(player, chest, step.get());
                return;
            }
        }
        requested = null;
    }

    public void cancel() {
        requested = null;
        awaitingTicks = 0;
        lifting = false;
        heldTicks = 0;
    }

    private void rise(ServerPlayer player, ItemStack chest, Jetpack.Thrust step) {
        BagPickup.giveAndSync(player, () -> {
            chest.set(Everdeep.JETPACK_SPENT.get(), step.pack().spent());
            return true;
        });
        double before = player.getY();
        player.setDeltaMovement(horizontal(player.getDeltaMovement()));
        player.move(MoverType.PLAYER, new Vec3(0, step.rise(), 0));
        if (player.getY() > before) player.resetFallDistance();
        player.serverLevel().getChunkSource().move(player);
        PacketDistributor.sendToPlayer(player, height(player.getY()));
    }

    Optional<Jetpack.Thrust> step(Siege siege, Participant player, Jetpack chest, boolean airborne) {
        var step = siege.thrust(player, chest, heldTicks > 0, airborne);
        lifting = step.isPresent();
        heldTicks = lifting ? heldTicks - 1 : 0;
        return step;
    }

    public boolean lifting() { return lifting; }

    // Position teleports suspend all movement. Only override Y and ground contact
    // until the client has applied the last height, leaving X/Z and aim to vanilla.
    public ServerboundMovePlayerPacket movement(ServerboundMovePlayerPacket move, double y) {
        if (!lifting && awaitingTicks == 0) return move;
        if (!move.hasPosition()) {
            if (!move.isOnGround()) return move;
            return move.hasRotation()
                    ? new ServerboundMovePlayerPacket.Rot(move.getYRot(0), move.getXRot(0), false)
                    : new ServerboundMovePlayerPacket.StatusOnly(false);
        }
        return move.hasRotation()
                ? new ServerboundMovePlayerPacket.PosRot(move.getX(0), y, move.getZ(0), move.getYRot(0), move.getXRot(0), false)
                : new ServerboundMovePlayerPacket.Pos(move.getX(0), y, move.getZ(0), false);
    }

    static Vec3 horizontal(Vec3 velocity) {
        return new Vec3(velocity.x, 0, velocity.z);
    }
}
