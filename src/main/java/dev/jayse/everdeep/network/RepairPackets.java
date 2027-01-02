package dev.jayse.everdeep.network;

import dev.jayse.everdeep.server.CoreRepairs;
import dev.jayse.everdeep.siege.CoreRepair;
import dev.jayse.everdeep.siege.Shop;
import dev.jayse.everdeep.siege.Siege;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class RepairPackets {
    public enum Mode { OPEN, UPDATE, CLOSE }

    public record Terms(int efficiency, int coinPrice, List<Shop.Lot> goods) {
        private static final StreamCodec<ByteBuf, Shop.Lot> LOT = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Shop.Lot::item,
                ByteBufCodecs.VAR_INT, Shop.Lot::count,
                ByteBufCodecs.VAR_INT, Shop.Lot::price, Shop.Lot::new);
        private static final StreamCodec<ByteBuf, Terms> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Terms::efficiency, ByteBufCodecs.VAR_INT, Terms::coinPrice,
                LOT.apply(ByteBufCodecs.list()), Terms::goods, Terms::new);
    }

    public record Menu(UUID token, double health, double maximum, long coins, Terms terms, Mode mode)
            implements CustomPacketPayload {
        public static Menu refresh(CoreRepair.Offer offer, Siege.View view) {
            boolean closed = offer.stage() != view.stage() || view.defeatPending();
            return from(offer, view, closed ? Mode.CLOSE : Mode.UPDATE);
        }

        public static Menu from(CoreRepair.Offer offer, Siege.View view, Mode mode) {
            var terms = new Terms(offer.efficiency(), view.repairPrice(), Shop.catalog(view));
            return new Menu(offer.token(), view.health(), view.maxHealth(), view.assets().coins(), terms, mode);
        }

        private static final Type<Menu> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "repair_menu"));
        static final StreamCodec<ByteBuf, Menu> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Menu::token,
                ByteBufCodecs.DOUBLE, Menu::health,
                ByteBufCodecs.DOUBLE, Menu::maximum,
                ByteBufCodecs.VAR_LONG, Menu::coins,
                Terms.CODEC, Menu::terms,
                ByteBufCodecs.VAR_INT.map(index -> Mode.values()[index], Mode::ordinal), Menu::mode, Menu::new);

        @Override public Type<Menu> type() { return TYPE; }
    }

    public sealed interface Action extends CustomPacketPayload permits Pay, Buy {
        UUID token();
    }

    public record Pay(UUID token, int option) implements Action {
        public static final int CANCEL = -1;
        private static final Type<Pay> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "repair_core"));

        @Override public Type<Pay> type() { return TYPE; }
    }

    public record Buy(UUID token, long number, String item) implements Action {
        private static final Type<Buy> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "buy_supplies"));
        static final StreamCodec<ByteBuf, Buy> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Buy::token, ByteBufCodecs.VAR_LONG, Buy::number,
                ByteBufCodecs.stringUtf8(128), Buy::item, Buy::new);

        @Override public Type<Buy> type() { return TYPE; }
    }

    public record Receipt(UUID token, long number, Shop.Result result, long coins) implements CustomPacketPayload {
        private static final Type<Receipt> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "purchase_result"));
        static final StreamCodec<ByteBuf, Receipt> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Receipt::token, ByteBufCodecs.VAR_LONG, Receipt::number,
                ByteBufCodecs.STRING_UTF8.map(Shop.Result::valueOf, Shop.Result::name), Receipt::result,
                ByteBufCodecs.VAR_LONG, Receipt::coins, Receipt::new);

        public String key() { return "everdeep.shop." + result.name().toLowerCase(Locale.ROOT); }

        @Override public Type<Receipt> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event, Consumer<Menu> open, Consumer<Receipt> received) {
        var registrar = event.registrar("4");
        registrar.playToClient(Menu.TYPE, Menu.CODEC, (menu, context) -> open.accept(menu));
        registrar.playToClient(Receipt.TYPE, Receipt.CODEC, (receipt, context) -> received.accept(receipt));
        registrar.playToServer(Buy.TYPE, Buy.CODEC,
                (request, context) -> CoreRepairs.queue((ServerPlayer) context.player(), request));
        registrar.playToServer(Pay.TYPE, StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Pay::token,
                ByteBufCodecs.VAR_INT, Pay::option, Pay::new),
                (pay, context) -> CoreRepairs.queue((ServerPlayer) context.player(), pay));
    }
}
