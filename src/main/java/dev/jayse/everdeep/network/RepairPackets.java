package dev.jayse.everdeep.network;

import dev.jayse.everdeep.server.CoreRepairs;
import dev.jayse.everdeep.siege.CoreRepair;
import dev.jayse.everdeep.siege.Siege;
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

    public record Menu(UUID token, double health, double maximum, long coins, int efficiency, Mode mode)
            implements CustomPacketPayload {
        public static Menu refresh(CoreRepair.Offer offer, Siege.View view) {
            boolean closed = offer.stage() != view.stage() || view.defeatPending();
            return from(offer, view, closed ? Mode.CLOSE : Mode.UPDATE);
        }

        public static Menu from(CoreRepair.Offer offer, Siege.View view, Mode mode) {
            return new Menu(offer.token(), view.health(), view.maxHealth(), view.assets().coins(), offer.efficiency(), mode);
        }

        private static final Type<Menu> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "repair_menu"));

        @Override public Type<Menu> type() { return TYPE; }
    }

    public record Pay(UUID token, int option) implements CustomPacketPayload {
        public static final int CANCEL = -1;
        private static final Type<Pay> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "repair_core"));

        @Override public Type<Pay> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event, Consumer<Menu> open) {
        var registrar = event.registrar("1");
        registrar.playToClient(Menu.TYPE, StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Menu::token,
                ByteBufCodecs.DOUBLE, Menu::health,
                ByteBufCodecs.DOUBLE, Menu::maximum,
                ByteBufCodecs.VAR_LONG, Menu::coins,
                ByteBufCodecs.VAR_INT, Menu::efficiency,
                ByteBufCodecs.VAR_INT.map(index -> Mode.values()[index], Mode::ordinal), Menu::mode,
                Menu::new), (menu, context) -> open.accept(menu));
        registrar.playToServer(Pay.TYPE, StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Pay::token,
                ByteBufCodecs.VAR_INT, Pay::option, Pay::new),
                (pay, context) -> CoreRepairs.queue((ServerPlayer) context.player(), pay));
    }
}
