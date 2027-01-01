package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.GearRarity;
import java.util.function.IntFunction;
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

public final class BagMenu extends ChestMenu {
    static final StreamCodec<FriendlyByteBuf, Bag.Open> OPEN = StreamCodec.of((buffer, open) -> {
        buffer.writeEnum(open.bag().kind());
        buffer.writeEnum(open.bag().rarity());
        buffer.writeByte(open.held());
    }, buffer -> new Bag(buffer.readEnum(Bag.Kind.class), buffer.readEnum(GearRarity.class))
            .open(buffer.readUnsignedByte()));

    private static final class Contents extends SimpleContainer {
        final Bag.Open open;

        Contents(Bag.Open open, Bag.Session<ItemStack> session) {
            super(open.bag().slots());
            this.open = open;
            // Only the server edits the item. On the client the menu receives ordinary slot updates.
            if (session != null) session.bind(getItems(), notify -> addListener(changed -> notify.run()));
        }

        boolean accepts(ItemStack stack) {
            return !stack.isEmpty() && open.bag().accepts(BagItem.cargo(stack));
        }
    }

    private final Bag.Session<ItemStack> session;

    public static ChestMenu fromNetwork(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        return new BagMenu(id, inventory, OPEN.decode(buffer), null);
    }

    BagMenu(int id, Inventory inventory, Bag.Open open, Bag.Session<ItemStack> session) {
        super(Everdeep.BAG_MENU.get(), id, inventory, new Contents(open, session), open.bag().slots() / 9);
        this.session = session;
    }

    Bag.Session<ItemStack> session() {
        return session;
    }

    static SimpleContainer forPickup(Player player, Bag.Session<ItemStack> bag) {
        if (player.containerMenu instanceof BagMenu menu && menu.session == bag) return menu.contents();
        return new Contents(bag.open(), bag);
    }

    private Contents contents() {
        return (Contents) getContainer();
    }

    public Bag bag() {
        return contents().open.bag();
    }

    Iterable<ItemStack> visibleContents(Inventory inventory, ItemStack bag, Iterable<ItemStack> stored) {
        var current = contents();
        return visibleContents(current.open, inventory::getItem, bag, stored, current.getItems());
    }

    static <T> Iterable<T> visibleContents(Bag.Open open, IntFunction<T> inventory, T bag,
                                           Iterable<T> stored, Iterable<T> slots) {
        // ChestMenu updates the open slots but omits the held offhand stack.
        return inventory.apply(open.held()) == bag ? slots : stored;
    }

    public int occupied() {
        return bag().occupied(i -> !getContainer().getItem(i).isEmpty());
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive() && !player.isSpectator() && (session == null || session.valid());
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
