package dev.jayse.everdeep.network;

import dev.jayse.everdeep.siege.Siege;
import java.util.function.Consumer;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record GolemSignal(State state, double health, long coins, int remaining) implements CustomPacketPayload {
    public enum State { CLEAR, WARNING, IMPACT }

    private static final Type<GolemSignal> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "golem_signal"));
    public static final GolemSignal CLEAR = new GolemSignal(State.CLEAR, 0, 0, 0);
    public static final GolemSignal IMPACT = new GolemSignal(State.IMPACT, 0, 0, 0);

    public static GolemSignal warning(Siege.View view) {
        return new GolemSignal(State.WARNING, view.health(), view.assets().coins(), view.remaining());
    }

    @Override public Type<GolemSignal> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event, Consumer<GolemSignal> show) {
        event.registrar("1").playToClient(TYPE, StreamCodec.composite(
                ByteBufCodecs.VAR_INT.map(i -> State.values()[i], State::ordinal), GolemSignal::state,
                ByteBufCodecs.DOUBLE, GolemSignal::health,
                ByteBufCodecs.VAR_LONG, GolemSignal::coins,
                ByteBufCodecs.VAR_INT, GolemSignal::remaining, GolemSignal::new),
                (signal, context) -> show.accept(signal));
    }
}
