package dev.jayse.everdeep.network;

import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record MiningSignal(int percent) implements CustomPacketPayload {
    private static final Type<MiningSignal> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "mining_bonus"));
    public static final StreamCodec<ByteBuf, MiningSignal> CODEC =
            ByteBufCodecs.VAR_INT.map(MiningSignal::new, MiningSignal::percent);

    @Override public Type<MiningSignal> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event, Consumer<MiningSignal> show) {
        event.registrar("1").playToClient(TYPE, CODEC, (signal, context) -> show.accept(signal));
    }
}
