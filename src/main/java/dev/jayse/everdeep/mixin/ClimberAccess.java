package dev.jayse.everdeep.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WallClimberNavigation.class)
public interface ClimberAccess {
    @Accessor("pathToPosition")
    void everdeep$climbTarget(BlockPos target);
}
