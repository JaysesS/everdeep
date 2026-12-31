package dev.jayse.everdeep.siege;

public record LavaCooler(GearRarity rarity, int spent) {
    public enum Target { SOURCE, FLOW, OTHER }

    public interface World {
        Target target(Cell pos);
        boolean replaceWithStone(Cell pos);
    }

    public int capacity() {
        return switch (rarity) {
            case COMMON -> 8;
            case UNCOMMON -> 16;
            case RARE -> 24;
            case EPIC -> 32;
            case LEGENDARY -> 48;
        };
    }

    public int remaining() { return Math.max(0, capacity() - spent); }

    LavaCooler use(Cell pos, World world) {
        if (remaining() == 0 || world.target(pos) == Target.OTHER || !world.replaceWithStone(pos)) return this;
        return new LavaCooler(rarity, spent + 1);
    }
}
