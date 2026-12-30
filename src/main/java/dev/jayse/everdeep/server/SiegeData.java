package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

public final class SiegeData extends SavedData {
    private static final Factory<SiegeData> FACTORY = new Factory<>(SiegeData::new, SiegeData::load);
    private static final int FORMAT = 1;
    private Siege siege = new Siege();
    private CompoundTag unsupported;

    public static SiegeData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "everdeep_siege");
    }

    public Siege siege() {
        if (unsupported != null) throw new IllegalStateException("Unsupported Everdeep save");
        return siege;
    }

    public boolean readable() {
        return unsupported == null;
    }

    public static Cell cell(BlockPos pos) {
        return new Cell(pos.getX(), pos.getY(), pos.getZ());
    }

    public static BlockPos pos(Cell cell) {
        return new BlockPos(cell.x(), cell.y(), cell.z());
    }

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            get(player.server).showStatus(player);
        }
    }

    public void showStatus(ServerPlayer player) {
        if (!readable()) {
            player.sendSystemMessage(Component.translatable("everdeep.save.unsupported"));
            return;
        }
        siege.view().ifPresent(view -> {
            var center = view.center();
            player.sendSystemMessage(Component.translatable("everdeep.core.status",
                    center.x(), center.y(), center.z(), view.health(), view.wave(), view.ticksLeft() / 1200));
        });
    }

    private static SiegeData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new SiegeData();
        if (tag.getInt("format") != FORMAT) {
            data.unsupported = tag.copy();
        } else if (tag.contains("center")) {
            data.siege = new Siege(new Siege.View(cell(BlockPos.of(tag.getLong("center"))),
                    tag.getDouble("health"), tag.getInt("wave"), tag.getInt("ticks")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (!readable()) return unsupported.copy();
        tag.putInt("format", FORMAT);
        siege.view().ifPresent(view -> {
            tag.putLong("center", pos(view.center()).asLong());
            tag.putDouble("health", view.health());
            tag.putInt("wave", view.wave());
            tag.putInt("ticks", view.ticksLeft());
        });
        return tag;
    }
}
