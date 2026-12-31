package dev.jayse.everdeep.siege;

import java.util.Locale;
import java.util.Optional;

public enum GearRarity {
    COMMON(0xffffff, "minecraft:copper_ingot"),
    UNCOMMON(0x55ff55, "minecraft:gold_ingot"),
    RARE(0x5599ff, "minecraft:diamond"),
    EPIC(0xd580ff, "minecraft:netherite_ingot"),
    LEGENDARY(0xff982e, null);

    private final int color;
    private final String material;

    GearRarity(int color, String material) {
        this.color = color;
        this.material = material;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
    public int color() { return color; }
    public Optional<String> upgradeMaterial() { return Optional.ofNullable(material); }

    Optional<GearRarity> upgrade(String ingredient) {
        if (material == null || !material.equals(ingredient)) return Optional.empty();
        return Optional.of(values()[ordinal() + 1]);
    }
}
