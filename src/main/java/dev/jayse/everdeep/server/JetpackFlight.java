package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.gear.BagPickup;
import dev.jayse.everdeep.gear.JetpackItem;
import dev.jayse.everdeep.network.JetpackPackets;
import dev.jayse.everdeep.siege.Jetpack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.Optional;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

// One per connection. Only the server tick can spend charge or change the height.
public final class JetpackFlight {
    public interface Controls {
        void everdeep$jetpackInput(boolean held);
    }

    private int heldTicks;
    private boolean lifting;
    private boolean confirmingHeight;
    private ItemStack requested;

    public void input(ServerPlayer player, boolean held) {
        var chest = player.getItemBySlot(EquipmentSlot.CHEST);
        requested = held && chest.getItem() instanceof JetpackItem ? chest : null;
        input(requested != null);
    }

    void input(boolean held) {
        heldTicks = held ? 4 : 0;
    }

    public boolean transferring(Vec3 pending) {
        return pending != null && !confirmingHeight;
    }

    // Vanilla moves back to the pending position when the receipt arrives.
    public Vec3 pendingPosition(Vec3 pending, double y) {
        return pending != null && confirmingHeight && lifting ? new Vec3(pending.x, y, pending.z) : pending;
    }

    void confirmHeight(Runnable send) {
        send.run();
        // The teleport hook first cancels all previous inputs, including our own.
        confirmingHeight = true;
    }

    public void tick(ServerPlayer player, boolean teleporting) {
        if (heldTicks == 0 && !lifting) return;
        if (teleporting || player.isChangingDimension() || player.isRemoved() || !player.isAlive()
                || player.isPassenger() || player.isSleeping() || player.isSpectator() || player.getAbilities().flying) {
            cancel();
            return;
        }
        var data = SiegeData.get(player.server);
        var chest = player.getItemBySlot(EquipmentSlot.CHEST);
        var pack = chest == requested && chest.getItem() instanceof JetpackItem ? JetpackItem.read(chest) : null;
        boolean airborne = !player.onGround() && !player.isInLiquid() && !player.isFallFlying();
        boolean wasLifting = lifting;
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
        if (wasLifting) {
            // Confirm the last server height once before accepting client gravity again.
            confirmHeight(() -> player.connection.teleport(player.getX(), player.getY(), player.getZ(),
                    player.getYRot(), player.getXRot(),
                    Set.of(RelativeMovement.X, RelativeMovement.Z, RelativeMovement.X_ROT, RelativeMovement.Y_ROT)));
        }
    }

    public void cancel() {
        requested = null;
        confirmingHeight = false;
        lifting = false;
        heldTicks = 0;
    }

    private static void rise(ServerPlayer player, ItemStack chest, Jetpack.Thrust step) {
        BagPickup.giveAndSync(player, () -> {
            chest.set(Everdeep.JETPACK_SPENT.get(), step.pack().spent());
            return true;
        });
        double before = player.getY();
        player.setDeltaMovement(horizontal(player.getDeltaMovement()));
        player.move(MoverType.PLAYER, new Vec3(0, step.rise(), 0));
        if (player.getY() > before) player.resetFallDistance();
        player.serverLevel().getChunkSource().move(player);
        PacketDistributor.sendToPlayer(player, new JetpackPackets.Height(player.getY()));
    }

    Optional<Jetpack.Thrust> step(Siege siege, Participant player, Jetpack chest, boolean airborne) {
        var step = siege.thrust(player, chest, heldTicks > 0, airborne);
        lifting = step.isPresent();
        heldTicks = lifting ? heldTicks - 1 : 0;
        return step;
    }

    public boolean lifting() { return lifting; }

    public double vertical(double actual, double reported) {
        return lifting ? actual : reported;
    }

    static Vec3 horizontal(Vec3 velocity) {
        return new Vec3(velocity.x, 0, velocity.z);
    }
}
