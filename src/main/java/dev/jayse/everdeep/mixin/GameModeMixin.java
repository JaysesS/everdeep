package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.jayse.everdeep.server.MiningSpeed;
import dev.jayse.everdeep.server.SiegePlayers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
abstract class GameModeMixin {
    @Shadow @Final protected ServerPlayer player;

    // Called only for a removed, harvestable block. The copy survives a broken last pickaxe.
    @WrapOperation(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;playerDestroy(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/item/ItemStack;)V"))
    private void everdeep$harvest(Block block, Level level, Player miner, BlockPos pos, BlockState state,
                                  BlockEntity entity, ItemStack tool, Operation<Void> harvest) {
        harvest.call(block, level, miner, pos, state, entity, tool);
        if (!state.isAir()) MiningSpeed.harvested(player, tool);
    }

    // NeoForge's cancellable event still sees the previous mode.
    @Inject(method = "changeGameModeForPlayer", at = @At("RETURN"))
    private void everdeep$admitAfterChange(GameType mode, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ()) SiegePlayers.modeChanged(player);
    }
}
