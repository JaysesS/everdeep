package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.WaveRecovery;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.entity.ChunkEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityStorage.class)
abstract class EntityStorageMixin {
    // By the time UNLOADED_TO_CHUNK fires, the entity data is already queued for writing.
    @Inject(method = "storeEntities", at = @At("HEAD"))
    private void everdeep$saveEnemies(ChunkEntities<Entity> chunk, CallbackInfo callback) {
        chunk.getEntities().flatMap(Entity::getPassengersAndSelf).forEach(WaveRecovery::beforeChunkSave);
    }
}
