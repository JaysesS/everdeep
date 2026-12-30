package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.jayse.everdeep.server.MiningStorage;
import java.nio.file.Path;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelStorageSource.LevelStorageAccess.class)
abstract class MiningStorageMixin implements MiningStorage {
    @Unique private volatile long everdeep$generation;

    @Override
    public void everdeep$select(long generation) {
        everdeep$generation = generation;
    }

    @Override
    public long everdeep$selected() {
        return everdeep$generation;
    }

    @ModifyReturnValue(method = "getDimensionPath", at = @At("RETURN"))
    private Path everdeep$generationPath(Path original, ResourceKey<Level> dimension) {
        return MiningStorage.folder(original, dimension, everdeep$generation);
    }
}
