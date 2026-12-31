package dev.jayse.everdeep.siege;

public record Jetpack(GearRarity rarity, int spent, boolean halfTick) {
    public record Thrust(Jetpack pack, double rise) {}

    public Jetpack(GearRarity rarity, int spent) {
        this(rarity, spent, false);
    }

    public int speed() { return 4 + rarity.ordinal(); }

    public int capacity() { return (4 + rarity.ordinal()) * 20; }

    public int remaining() { return Math.max(0, capacity() - spent); }

    Thrust fire() {
        return new Thrust(new Jetpack(rarity, spent + 1, halfTick), speed() / 20.0);
    }

    Jetpack recharge() {
        return new Jetpack(rarity, halfTick ? spent - 1 : spent, !halfTick);
    }
}
