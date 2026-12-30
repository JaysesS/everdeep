package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import java.nio.file.Path;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

public interface MiningStorage {
    ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "mining"));

    void everdeep$select(long generation);
    long everdeep$selected();

    static Path folder(Path original, ResourceKey<Level> dimension, long generation) {
        if (dimension != WORLD || generation == 0) return original;
        return original.resolve("generations").resolve(Long.toString(generation));
    }
}
