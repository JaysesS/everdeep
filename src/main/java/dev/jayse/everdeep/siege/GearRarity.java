package dev.jayse.everdeep.siege;

import java.util.Locale;
import java.util.Optional;

public enum GearRarity {
    COMMON("minecraft:copper_ingot"),
    UNCOMMON("minecraft:gold_ingot"),
    RARE("minecraft:diamond"),
    EPIC("minecraft:netherite_ingot"),
    LEGENDARY(null);

    public interface Crafting<T> {
        GearRarity rarity(T stack);
        String id(T stack);
        T copy(T stack);
        void setRarity(T stack, GearRarity rarity);
    }

    private final String material;

    GearRarity(String material) {
        this.material = material;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
    public Optional<String> upgradeMaterial() { return Optional.ofNullable(material); }

    Optional<GearRarity> upgrade(String ingredient) {
        if (material == null || !material.equals(ingredient)) return Optional.empty();
        return Optional.of(values()[ordinal() + 1]);
    }
}
