package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.GearRarity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

public final class BagMenu extends ChestMenu {
    static final StreamCodec<FriendlyByteBuf, Bag.Open> OPEN = StreamCodec.of((buffer, open) -> {
        buffer.writeEnum(open.bag().kind());
        buffer.writeEnum(open.bag().rarity());
        buffer.writeByte(open.held());
    }, buffer -> new Bag(buffer.readEnum(Bag.Kind.class), buffer.readEnum(GearRarity.class))
            .open(buffer.readUnsignedByte()));

    private static final class Contents extends SimpleContainer {
        final Bag.Open open;

        Contents(Bag.Open open) {
            super(open.bag().slots());
            this.open = open;
        }

        boolean accepts(ItemStack stack) {
            return !stack.isEmpty() && open.bag().accepts(BagItem.cargo(stack));
        }
    }

    private final ItemStack source;

    public static ChestMenu fromNetwork(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        return new BagMenu(id, inventory, OPEN.decode(buffer), null);
    }

    BagMenu(int id, Inventory inventory, Bag.Open open, ItemStack source) {
        super(Everdeep.BAG_MENU.get(), id, inventory, new Contents(open), open.bag().slots() / 9);
        this.source = source;
        // Only the server edits the item. On the client the menu receives ordinary slot updates.
        if (source != null) {
            var storage = contents();
            BagItem.contents(source).copyInto(storage.getItems());
            storage.addListener(changed -> {
                source.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(storage.getItems()));
                inventory.setChanged();
            });
        }
    }

    private Contents contents() {
        return (Contents) getContainer();
    }

    public Bag bag() {
        return contents().open.bag();
    }

    public int occupied() {
        return bag().occupied(i -> !getContainer().getItem(i).isEmpty());
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive() && !player.isSpectator() && (source == null || source.getCount() == 1
                && player.getInventory().getItem(contents().open.held()) == source);
    }

    // ChestMenu installs its slots during super(), when only the container is available.
    @Override
    protected Slot addSlot(Slot slot) {
        var storage = contents();
        int index = slot.getContainerSlot();
        if (slot.container == storage) {
            return super.addSlot(new Slot(storage, index, slot.x, slot.y) {
                @Override
                public boolean mayPlace(ItemStack stack) { return storage.accepts(stack); }
            });
        }
        if (!storage.open.canMove(index)) {
            return super.addSlot(new Slot(slot.container, index, slot.x, slot.y) {
                @Override
                public boolean mayPickup(Player player) { return false; }
                @Override
                public boolean mayPlace(ItemStack stack) { return false; }
            });
        }
        return super.addSlot(slot);
    }

    @Override
    public void clicked(int id, int button, ClickType type, Player player) {
        if (!stillValid(player)) return;
        int target = id >= bag().slots() && id < slots.size() ? slots.get(id).getContainerSlot() : -1;
        var open = contents().open;
        if (type == ClickType.SWAP ? !open.canSwap(target, button) : !open.canMove(target)) return;
        super.clicked(id, button, type, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = slots.get(index);
        // Vanilla merges into existing stacks without asking mayPlace.
        if (slot.container != getContainer() && (!slot.mayPickup(player) || !contents().accepts(slot.getItem()))) {
            return ItemStack.EMPTY;
        }
        return super.quickMoveStack(player, index);
    }
}
