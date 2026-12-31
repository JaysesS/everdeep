package dev.jayse.everdeep.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PathNavigation.class)
public interface NavigationAccess {
    @Accessor("targetPos")
    void everdeep$destination(BlockPos target);

    @Accessor("hasDelayedRecomputation")
    void everdeep$delayed(boolean delayed);
}
