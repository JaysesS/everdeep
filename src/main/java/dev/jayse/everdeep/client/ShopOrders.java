package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.RepairPackets.Buy;
import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Receipt;
import dev.jayse.everdeep.siege.Shop;
import java.util.List;
import java.util.function.Consumer;

final class ShopOrders {
    private static final int PAGE_SIZE = 4;
    private int page;
    private Menu menu;
    private long nextPurchase;
    private Receipt receipt;

    ShopOrders(Menu menu) { this.menu = menu; }
    Menu menu() { return menu; }
    Receipt latest() { return receipt; }
    int page() { return page; }
    int pageCount() { return Math.ceilDiv(menu.terms().goods().size(), PAGE_SIZE); }

    void turn(int step) {
        if (page + step >= 0 && page + step < pageCount()) page += step;
    }

    List<Shop.Lot> visible() {
        var goods = menu.terms().goods();
        int first = page * PAGE_SIZE;
        return goods.subList(first, Math.min(first + PAGE_SIZE, goods.size()));
    }

    Buy buy(Shop.Lot lot) {
        return new Buy(menu.token(), nextPurchase++, lot.item());
    }

    boolean update(Menu menu) {
        boolean changed = !this.menu.terms().equals(menu.terms());
        this.menu = menu;
        if (page >= pageCount()) page = 0;
        return changed;
    }

    void receive(Receipt receipt, Consumer<Receipt> message) {
        boolean latest = receipt.number() == nextPurchase - 1;
        if (latest) this.receipt = receipt;
        if (!latest || receipt.result() != Shop.Result.BOUGHT) message.accept(receipt);
    }
}
