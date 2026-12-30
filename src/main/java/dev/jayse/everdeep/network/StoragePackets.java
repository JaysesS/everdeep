package dev.jayse.everdeep.network;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class StoragePackets {
    public record Update(UUID token, boolean open, boolean closed, Map<String, BigInteger> rows)
            implements CustomPacketPayload {
        private static final Type<Update> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "core_stock"));
        private static final int BATCH = 128;

        @Override public Type<Update> type() { return TYPE; }

        public static List<Update> changes(UUID token, Map<String, BigInteger> previous, Map<String, BigInteger> stock) {
            if (previous == stock) return List.of();
            boolean open = previous == null;
            var changed = new HashMap<>(stock);
            if (!open) previous.forEach((id, count) -> {
                if (count.equals(stock.get(id))) changed.remove(id);
                else if (!stock.containsKey(id)) changed.put(id, BigInteger.ZERO);
            });
            var packets = new ArrayList<Update>();
            var rows = new HashMap<String, BigInteger>();
            for (var entry : changed.entrySet()) {
                if (rows.size() == BATCH) {
                    packets.add(new Update(token, open, false, Map.copyOf(rows)));
                    rows.clear();
                    open = false;
                }
                rows.put(entry.getKey(), entry.getValue());
            }
            if (open || !rows.isEmpty()) packets.add(new Update(token, open, false, Map.copyOf(rows)));
            return packets;
        }

        public void apply(Map<String, BigInteger> stock) {
            if (open) stock.clear();
            rows.forEach((id, count) -> {
                if (count.signum() == 0) stock.remove(id);
                else stock.put(id, count);
            });
        }
    }

    public record Take(UUID token, long number, String item) implements CustomPacketPayload {
        private static final Type<Take> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "take_stock"));

        @Override public Type<Take> type() { return TYPE; }
    }

    public record Receipt(UUID token, String item, int count) implements CustomPacketPayload {
        private static final Type<Receipt> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "received_stock"));

        @Override public Type<Receipt> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event, Consumer<Update> update,
                                Consumer<Receipt> received, BiConsumer<ServerPlayer, Take> take) {
        var registrar = event.registrar("1");
        registrar.playToClient(Update.TYPE, StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Update::token, ByteBufCodecs.BOOL, Update::open,
                ByteBufCodecs.BOOL, Update::closed,
                ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8,
                        ByteBufCodecs.BYTE_ARRAY.map(BigInteger::new, BigInteger::toByteArray), Update.BATCH),
                Update::rows, Update::new), (packet, context) -> update.accept(packet));
        registrar.playToClient(Receipt.TYPE, StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Receipt::token, ByteBufCodecs.STRING_UTF8, Receipt::item,
                ByteBufCodecs.VAR_INT, Receipt::count, Receipt::new),
                (packet, context) -> received.accept(packet));
        registrar.playToServer(Take.TYPE, StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Take::token, ByteBufCodecs.VAR_LONG, Take::number,
                ByteBufCodecs.STRING_UTF8, Take::item, Take::new),
                (packet, context) -> take.accept((ServerPlayer) context.player(), packet));
    }
}
