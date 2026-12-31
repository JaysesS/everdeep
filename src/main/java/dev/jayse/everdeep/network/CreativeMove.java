package dev.jayse.everdeep.network;

import dev.jayse.everdeep.gear.CreativeInventory;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.CreativeTransfer.Action;
import dev.jayse.everdeep.siege.CreativeTransfer.Change;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;
import java.util.function.UnaryOperator;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Changes use the player's inventory indices. CreativePickup replies use InventoryMenu indices.
public record CreativeMove<T>(long number, Action action, List<Change<T>> changes) implements CustomPacketPayload {
    public static final int CURSOR = InventoryMenu.SHIELD_SLOT + 1;

    // A prior rejection may still be in flight. Confirm accepted slots and cursor as well.
    public void reply(Artifacts.Inventory<T> items, IntUnaryOperator slot, Consumer<CreativePickup<T>> send) {
        for (var change : changes) {
            int i = change.slot();
            if (i < 0 || i >= items.slots()) continue;
            int target = i == items.slots() - 1 ? CURSOR : slot.applyAsInt(i);
            send.accept(new CreativePickup<>(target, items.item(i)));
        }
    }

    public CreativeMove<T> resolve(UnaryOperator<T> contents) {
        return new CreativeMove<>(number, action, changes.stream()
                .map(c -> new Change<>(c.slot(), c.before(), contents.apply(c.after()))).toList());
    }

    private static final Type<CreativeMove<ItemStack>> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "creative_move"));

    @Override public Type<CreativeMove<ItemStack>> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        var stack = ItemStack.validatedStreamCodec(ItemStack.OPTIONAL_STREAM_CODEC);
        var change = StreamCodec.composite(ByteBufCodecs.VAR_INT, Change<ItemStack>::slot,
                stack, Change<ItemStack>::before, stack, Change<ItemStack>::after, Change<ItemStack>::new);
        var changes = change.apply(ByteBufCodecs.list(CURSOR - InventoryMenu.ARMOR_SLOT_START + 1));
        StreamCodec<RegistryFriendlyByteBuf, Action> action = StreamCodec.of(
                (buffer, value) -> buffer.writeEnum(value), buffer -> buffer.readEnum(Action.class));
        event.registrar("2").playToServer(TYPE, StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, CreativeMove<ItemStack>::number, action, CreativeMove<ItemStack>::action,
                changes, CreativeMove<ItemStack>::changes, CreativeMove::new),
                (packet, context) -> CreativeInventory.apply((ServerPlayer) context.player(), packet));
    }
}
