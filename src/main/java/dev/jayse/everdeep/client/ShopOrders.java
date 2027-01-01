package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.RepairPackets.Buy;
import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Receipt;
import dev.jayse.everdeep.siege.Shop;
import java.util.function.Consumer;

final class ShopOrders {
    private Menu menu;
    private long nextPurchase;
    private Receipt receipt;

    ShopOrders(Menu menu) { this.menu = menu; }
    Menu menu() { return menu; }
    Receipt latest() { return receipt; }

    Buy buy(Shop.Lot lot) {
        return new Buy(menu.token(), nextPurchase++, lot.item());
    }

    boolean update(Menu menu) {
        boolean changed = !this.menu.terms().equals(menu.terms());
        this.menu = menu;
        return changed;
    }

    void receive(Receipt receipt, Consumer<Receipt> message) {
        boolean latest = receipt.number() == nextPurchase - 1;
        if (latest) this.receipt = receipt;
        if (!latest || receipt.result() != Shop.Result.BOUGHT) message.accept(receipt);
    }
}
