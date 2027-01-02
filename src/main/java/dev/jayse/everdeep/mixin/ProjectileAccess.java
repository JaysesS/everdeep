package dev.jayse.everdeep.mixin;

import java.util.UUID;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({Projectile.class, AreaEffectCloud.class})
public interface ProjectileAccess {
    @Accessor("ownerUUID")
    UUID everdeep$ownerId();
}
