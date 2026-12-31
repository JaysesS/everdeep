package dev.jayse.everdeep.network;

import dev.jayse.everdeep.mixin.MenuAccess;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// The slot number belongs to InventoryMenu, even while a creative category is open.
public record CreativePickup<T>(int slot, T stack) implements CustomPacketPayload {
    private static final Type<CreativePickup<ItemStack>> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "creative_pickup"));

    @Override public Type<CreativePickup<ItemStack>> type() { return TYPE; }

    public static <T> CreativePickup<T> cursor(T stack) { return new CreativePickup<>(CreativeMove.CURSOR, stack); }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CreativePickup<ItemStack>::slot,
                ItemStack.OPTIONAL_STREAM_CODEC, CreativePickup<ItemStack>::stack, CreativePickup::new),
                (packet, context) -> {
                    var menu = context.player().inventoryMenu;
                    packet.apply((i, item) -> menu.getSlot(i).set(item),
                            ((MenuAccess) menu).everdeep$lastSlots(), ItemStack::copy, menu::setCarried);
                });
    }

    public void apply(BiConsumer<Integer, T> replace, List<T> lastSlots, UnaryOperator<T> copy, Consumer<T> cursor) {
        if (slot == CreativeMove.CURSOR) cursor.accept(copy.apply(stack));
        else apply(replace, lastSlots, copy);
    }

    // The next creative click compares against lastSlots. Update it without echoing
    // this server change back as a player action or touching the carried stack.
    public void apply(BiConsumer<Integer, T> replace, List<T> lastSlots, UnaryOperator<T> copy) {
        replace.accept(slot, copy.apply(stack));
        lastSlots.set(slot, stack);
    }
}
