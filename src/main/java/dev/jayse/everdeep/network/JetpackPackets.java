package dev.jayse.everdeep.network;

import dev.jayse.everdeep.server.JetpackFlight;
import java.util.function.DoubleConsumer;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class JetpackPackets {
    public record Input(boolean held) implements CustomPacketPayload {
        private static final Type<Input> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "jetpack_input"));
        @Override public Type<Input> type() { return TYPE; }
    }

    public record Height(double y) implements CustomPacketPayload {
        private static final Type<Height> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "jetpack_height"));
        @Override public Type<Height> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event, DoubleConsumer height) {
        var registrar = event.registrar("1");
        registrar.playToServer(Input.TYPE, ByteBufCodecs.BOOL.map(Input::new, Input::held),
                (message, context) -> {
                    var player = (ServerPlayer) context.player();
                    ((JetpackFlight.Controls) player.connection).everdeep$jetpackInput(message.held());
                });
        registrar.playToClient(Height.TYPE, ByteBufCodecs.DOUBLE.map(Height::new, Height::y),
                (message, context) -> height.accept(message.y()));
    }
}
