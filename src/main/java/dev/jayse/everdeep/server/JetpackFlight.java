package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.JetpackPackets;
import dev.jayse.everdeep.siege.Jetpack;
import dev.jayse.everdeep.siege.Participant;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

// One per connection. Only the server tick can spend charge or change the height.
public final class JetpackFlight<T> {
    public interface Controls {
        void everdeep$jetpackInput(boolean held);
        void everdeep$jetpackReceipt(JetpackPackets.Receipt receipt);
    }

    public interface Pilot<T> {
        T equipped();
        boolean available();
        boolean airborne();
        boolean supported();
        boolean inPortal();
        SiegeData data();
        Participant member();
        Jetpack read(T pack);
        void save(T pack, Jetpack state);
        double rise(double step);
        void send(JetpackPackets.Height height);
    }

    private int heldTicks;
    private boolean lifting;
    private long sequence;
    private int awaitingTicks;
    private T requested;

    public void input(Pilot<T> pilot, boolean held) {
        requested = held ? pilot.equipped() : null;
        heldTicks = requested == null ? 0 : 4;
    }

    public void received(JetpackPackets.Receipt receipt) {
        if (receipt.sequence() == sequence) awaitingTicks = 0;
    }

    public void tick(Pilot<T> pilot, boolean teleporting) {
        if (awaitingTicks > 0) awaitingTicks--;
        var chest = pilot.equipped();
        if (chest == null) {
            stop();
            return;
        }
        if (teleporting || !pilot.available()) {
            cancel();
            return;
        }
        var pack = pilot.read(chest);
        if (heldTicks > 0 && chest == requested) {
            var step = pilot.data().siege().thrust(pilot.member(), pack, true, pilot.airborne());
            if (step.isPresent()) {
                lift(pilot, chest, step.get());
                return;
            }
        }
        stop();
        if (pack.spent() > 0) {
            var data = pilot.data();
            var member = pilot.member();
            boolean transferring = pilot.inPortal() || data.gateRequests.containsKey(member.id());
            data.siege().recharge(member, pack, pilot.supported(), transferring)
                    .ifPresent(charged -> pilot.save(chest, charged));
        }
    }

    private void lift(Pilot<T> pilot, T chest, Jetpack.Thrust step) {
        lifting = true;
        heldTicks--;
        pilot.save(chest, step.pack());
        double y = pilot.rise(step.rise());
        if (!lifting) return; // A teleport during movement cancels the flight.
        awaitingTicks = 20;
        pilot.send(new JetpackPackets.Height(y, ++sequence));
    }

    public void cancel() {
        stop();
        awaitingTicks = 0;
    }

    private void stop() {
        requested = null;
        lifting = false;
        heldTicks = 0;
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
}
