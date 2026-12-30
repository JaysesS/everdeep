package dev.jayse.everdeep.mixin;

import java.util.concurrent.Executor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MinecraftServer.class)
public interface ServerAccess {
    @Accessor("storageSource")
    LevelStorageSource.LevelStorageAccess everdeep$storage();

    @Accessor("executor")
    Executor everdeep$executor();
}
