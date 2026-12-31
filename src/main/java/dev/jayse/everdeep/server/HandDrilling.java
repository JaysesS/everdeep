package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.gear.HandDrillItem;
import dev.jayse.everdeep.mixin.EquipmentAccess;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.HandDrill;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.neoforge.event.EventHooks;

public final class HandDrilling implements HandDrill.World {
    private final ServerPlayer player;
    private final ServerLevel level;
    private final BlockPos center;
    private final ItemStack stack;
    private final HandDrill drill;
    private HandDrill.Pass pass;
    private BlockPos breaking;

    private HandDrilling(ServerPlayer player, BlockPos center) {
        this.player = player;
        this.level = player.serverLevel();
        this.center = center.immutable();
        this.stack = player.getMainHandItem();
        this.drill = HandDrillItem.read(stack);
    }

    public static void begin(ServerPlayer player, UseOnContext context) {
        var data = SiegeData.get(player.server);
        if (!data.readable() || data.drills.containsKey(player.getUUID()) || SiegePause.restricted(player)) return;
        var action = new HandDrilling(player, context.getClickedPos());
        if (!action.valid()) return;
        var cycle = plan(data.siege(), SiegePlayers.member(player), action.drill, context, action,
                (EquipmentAccess) player);
        if (cycle.isEmpty()) {
            player.displayClientMessage(Component.translatable("everdeep.hand_drill.blocked"), true);
            return;
        }
        action.pass = cycle.get();
        data.drills.put(player.getUUID(), action);
        player.displayClientMessage(Component.translatable("everdeep.hand_drill.start", action.pass.ticks()), true);
    }

    static Optional<HandDrill.Pass> plan(Siege siege, Participant miner, HandDrill drill,
                                         UseOnContext click, HandDrill.World world, EquipmentAccess equipment) {
        // A hotbar switch and use can arrive before the next LivingEntity tick.
        equipment.everdeep$updateEquipment();
        var axis = switch (click.getClickedFace().getAxis()) {
            case X -> HandDrill.Axis.X;
            case Y -> HandDrill.Axis.Y;
            case Z -> HandDrill.Axis.Z;
        };
        return siege.drill(miner, drill, SiegeData.cell(click.getClickedPos()), axis, world);
    }

    static void tick(MinecraftServer server, SiegeData data) {
        if (data.drills.isEmpty()) return;
        for (var action : List.copyOf(data.drills.values())) {
            var id = action.player.getUUID();
            if (server.getPlayerList().getPlayer(id) != action.player || !action.valid() || action.finish()) {
                data.drills.remove(id, action);
            }
        }
    }

    private boolean valid() {
        return holdingDrill() && drill.equals(HandDrillItem.read(stack));
    }

    private boolean holdingDrill() {
        return player.isAlive() && !player.isRemoved() && !player.isSpectator() && player.serverLevel() == level
                && player.getMainHandItem() == stack && !stack.isEmpty()
                && player.canInteractWithBlock(center, 1) && !SiegePause.restricted(player);
    }

    private boolean finish() {
        if (!pass.advance(1, this)) return false;
        MiningSpeed.mined(player, pass.mined());
        int left = stack.isEmpty() ? 0 : stack.getMaxDamage() - stack.getDamageValue();
        player.displayClientMessage(Component.translatable("everdeep.hand_drill.result", pass.mined(), left), true);
        return true;
    }

    // Only the active pass may use the ordinary player block-breaking path.
    public static boolean breaking(ServerPlayer player, BlockPos pos) {
        var action = SiegeData.get(player.server).drills.get(player.getUUID());
        return action != null && action.player == player && pos.equals(action.breaking);
    }

    @Override public HandDrill.Rock rock(Cell cell) {
        var pos = SiegeData.pos(cell);
        if (!level.isInWorldBounds(pos) || !level.mayInteract(player, pos)) return null;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        if (state.getBlock() instanceof CoreBlock || !state.is(BlockTags.MINEABLE_WITH_PICKAXE)
                || state.is(BlockTags.INCORRECT_FOR_DIAMOND_TOOL)) return null;
        var tier = state.is(BlockTags.INCORRECT_FOR_IRON_TOOL) ? HandDrill.Level.DIAMOND : HandDrill.Level.IRON;
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        return new HandDrill.Rock(id, tier, state.getDestroySpeed(level, pos), !state.getFluidState().isEmpty(),
                state.hasBlockEntity(), BaseConstruction.marked(chunk, cell, id));
    }

    @Override public float speed(Cell cell) {
        var pos = SiegeData.pos(cell);
        return player.getDigSpeed(level.getBlockState(pos), pos);
    }

    @Override public boolean mine(Cell cell) {
        var pos = SiegeData.pos(cell);
        var state = level.getBlockState(pos);
        if (!holdingDrill() || !state.canHarvestBlock(level, pos, player)) return false;
        breaking = pos;
        try {
            return player.gameMode.destroyBlock(pos) && !level.getBlockState(pos).is(state.getBlock());
        } finally {
            breaking = null;
        }
    }

    @Override public int applyWear() {
        var before = stack.copy();
        stack.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        if (stack.isEmpty()) {
            EventHooks.onPlayerDestroyItem(player, before, InteractionHand.MAIN_HAND);
            return before.getMaxDamage() - before.getDamageValue();
        }
        return stack.getDamageValue() - before.getDamageValue();
    }
}
