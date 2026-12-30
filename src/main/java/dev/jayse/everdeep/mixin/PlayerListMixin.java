package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.jayse.everdeep.server.MiningWorlds;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerList.class)
abstract class PlayerListMixin {
    @WrapOperation(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;load(Lnet/minecraft/server/level/ServerPlayer;)Ljava/util/Optional;"))
    private Optional<CompoundTag> everdeep$checkGeneration(PlayerList list, ServerPlayer player,
                                                          Operation<Optional<CompoundTag>> load) {
        var spawn = player.position();
        return load.call(list, player).map(tag -> MiningWorlds.redirect(player, tag, spawn));
    }
}
