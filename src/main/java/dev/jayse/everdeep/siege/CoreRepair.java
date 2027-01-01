package dev.jayse.everdeep.siege;

import java.util.UUID;

public final class CoreRepair {
    public static final int PRICE = 10;

    public enum Result { REPAIRED, CLOSED, FULL, INSUFFICIENT }

    public enum Payment {
        IRON(100), GOLD(200), DIAMOND(500), COINS(100);

        private final int health;

        Payment(int health) {
            this.health = health;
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
