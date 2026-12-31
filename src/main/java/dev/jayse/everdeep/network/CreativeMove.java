package dev.jayse.everdeep.network;

import dev.jayse.everdeep.gear.CreativeInventory;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// The personal slots of InventoryMenu and its cursor form one creative action.
public record CreativeMove<T>(List<Change<T>> changes, boolean drop) implements CustomPacketPayload {
    public static final int CURSOR = InventoryMenu.SHIELD_SLOT + 1;
    public record Change<T>(int slot, T before, T after) {}

    public CreativeMove(List<Change<T>> changes) { this(changes, false); }
    public CreativeMove<T> dropping() { return new CreativeMove<>(changes, true); }

    private static final Type<CreativeMove<ItemStack>> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "creative_move"));

    @Override public Type<CreativeMove<ItemStack>> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        var stack = ItemStack.validatedStreamCodec(ItemStack.OPTIONAL_STREAM_CODEC);
        var change = StreamCodec.composite(ByteBufCodecs.VAR_INT, Change<ItemStack>::slot,
                stack, Change<ItemStack>::before, stack, Change<ItemStack>::after, Change<ItemStack>::new);
        var changes = change.apply(ByteBufCodecs.list(CURSOR - InventoryMenu.ARMOR_SLOT_START + 1));
        event.registrar("1").playToServer(TYPE, StreamCodec.composite(
                changes, CreativeMove<ItemStack>::changes, ByteBufCodecs.BOOL, CreativeMove<ItemStack>::drop, CreativeMove::new),
                (packet, context) -> CreativeInventory.apply((ServerPlayer) context.player(), packet));
    }
}
