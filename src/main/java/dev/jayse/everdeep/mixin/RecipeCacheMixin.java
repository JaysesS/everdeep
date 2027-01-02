package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.SiegeData;
import dev.jayse.everdeep.siege.PermanentRewards.Reward;
import java.lang.ref.WeakReference;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeCache;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RecipeCache.class)
abstract class RecipeCacheMixin {
    @Shadow private WeakReference<RecipeManager> cachedRecipeManager;
    @Unique private Set<Reward> everdeep$unlocked;

    // The crafter caches misses too. Let its own validation drop them when a recipe becomes available.
    @Inject(method = "validateRecipeManager", at = @At("HEAD"))
    private void everdeep$checkUnlocks(Level level, CallbackInfo callback) {
        if (!(level instanceof ServerLevel world)) return;
        var data = SiegeData.get(world.getServer());
        Set<Reward> unlocked = data.readable() ? data.siege().permanent().unlocked() : Set.of();
        if (!unlocked.equals(everdeep$unlocked)) {
            cachedRecipeManager.clear();
            everdeep$unlocked = unlocked;
        }
    }
}
