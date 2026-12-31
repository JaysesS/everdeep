package dev.jayse.everdeep.siege;

public record Jetpack(GearRarity rarity, int spent) {
    public record Thrust(Jetpack pack, double rise) {}

    public int speed() { return 4 + rarity.ordinal(); }

    public int capacity() { return (4 + rarity.ordinal()) * 20; }

    public int remaining() { return Math.max(0, capacity() - spent); }

    Thrust fire() {
        return new Thrust(new Jetpack(rarity, spent + 1), speed() / 20.0);
    }
}
