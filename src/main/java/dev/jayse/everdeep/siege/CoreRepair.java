package dev.jayse.everdeep.siege;

import java.util.OptionalLong;
import java.util.UUID;

public final class CoreRepair {
    static final int PRICE = 10;

    static int price(int base, int discounts) {
        return (int) Math.max(1, Math.ceilDiv(base * (10L - discounts), 10L));
    }

    public enum Result { REPAIRED, CLOSED, FULL, INSUFFICIENT }

    public interface Materials {
        boolean consume(Payment payment);
        default long received(Shop.Order order) { return order.paid(); }
    }

    public record Expense(UUID player, int siege, Payment payment, long spent, long received,
                          OptionalLong shopLimit) {}

    public enum Payment {
        IRON(100, "minecraft:iron_ingot"), GOLD(200, "minecraft:gold_ingot"),
        DIAMOND(500, "minecraft:diamond"), COINS(100, "");

        private final int health;
        private final String item;

        Payment(int health, String item) {
            this.health = health;
            this.item = item;
        }

        public String item() {
            return item;
        }

        public int restores(int efficiency) {
            return health * efficiency / 100;
        }
    }

    public record Offer(UUID token, Cell part, long battle, Siege.Stage stage, int efficiency, long nextPurchase) {
        Offer afterPurchaseRequest() {
            return new Offer(token, part, battle, stage, efficiency, nextPurchase + 1);
        }

        public int restores(Payment payment) {
            return payment.restores(efficiency);
        }
    }
}
