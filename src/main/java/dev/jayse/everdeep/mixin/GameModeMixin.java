package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.jayse.everdeep.server.MiningSpeed;
import dev.jayse.everdeep.server.PickaxeProgress;
import dev.jayse.everdeep.server.PickaxeProgress.Swing;
import dev.jayse.everdeep.server.SiegePlayers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
abstract class GameModeMixin {
    @Shadow @Final protected ServerPlayer player;
    @Shadow private int gameTicks;
    @Shadow private int destroyProgressStart;
    @Shadow private boolean hasDelayedDestroy;
    @Shadow private boolean isDestroyingBlock;
    @Unique private Swing everdeep$current;
    @Unique private Swing everdeep$delayed;

    @Unique
    private boolean everdeep$refreshTool() {
        return MiningSpeed.refreshTool(player, isDestroyingBlock ? everdeep$current : null,
                hasDelayedDestroy ? everdeep$delayed : null);
    }

    // Vanilla increments gameTicks next and samples only the delayed target in this branch.
    @Inject(method = "tick", at = @At("HEAD"))
    private void everdeep$parallelProgress(CallbackInfo callback) {
        PickaxeProgress.beforeTick(isDestroyingBlock, hasDelayedDestroy, this::everdeep$refreshTool, () -> {
            if (everdeep$current != null) everdeep$current.whileDelayed(player, gameTicks + 1 - destroyProgressStart);
        });
    }

    @WrapOperation(method = "handleBlockBreakAction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getDestroyProgress(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F"))
    private float everdeep$pickaxe(BlockState state, Player miner, BlockGetter level, BlockPos pos,
                                   Operation<Float> measure, BlockPos target, Action action) {
        boolean wearing = everdeep$refreshTool();
        float rate = measure.call(state, miner, level, pos);
        if (action == Action.START_DESTROY_BLOCK) {
            everdeep$current = Swing.start(player, pos, state, rate, wearing);
            return rate;
        }
        // A delayed finish can continue while another block is being targeted.
        if (!hasDelayedDestroy) everdeep$delayed = everdeep$current;
        return everdeep$current == null ? rate :
                everdeep$current.rate(player, pos, state, gameTicks - destroyProgressStart, rate);
    }

    @ModifyExpressionValue(method = "incrementDestroyProgress", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getDestroyProgress(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F"))
    private float everdeep$progress(float rate, BlockState state, BlockPos pos, int start) {
        var swing = hasDelayedDestroy ? everdeep$delayed : everdeep$current;
        return swing == null ? rate : swing.rate(player, pos, state, gameTicks - start, rate);
    }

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
