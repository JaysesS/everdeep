package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

public final class SiegeData extends SavedData {
    private static final Factory<SiegeData> FACTORY = new Factory<>(SiegeData::new, SiegeData::load);
    private static final int FORMAT = 2;
    private Siege siege = new Siege();
    private CompoundTag unsupported;
    boolean areaLoaded;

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

    public static int participants(MinecraftServer server) {
        return (int) server.getPlayerList().getPlayers().stream().filter(p -> !p.isSpectator()).count();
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
                    center.x(), center.y(), center.z(), view.health()));
            player.sendSystemMessage(SiegeMessages.phase(view));
            for (var group : view.wave().groups()) {
                player.sendSystemMessage(SiegeMessages.group(group));
            }
        });
    }

    private static SiegeData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new SiegeData();
        int format = tag.getInt("format");
        if (format != FORMAT && format != 1) {
            data.unsupported = tag.copy();
        } else if (tag.contains("center")) {
            var center = cell(BlockPos.of(tag.getLong("center")));
            var defenders = new HashSet<UUID>();
            for (var id : tag.getList("defenders", Tag.TAG_INT_ARRAY)) defenders.add(NbtUtils.loadUUID(id));
            var stage = format == 1 ? Siege.Stage.PREPARATION : Siege.Stage.valueOf(tag.getString("stage"));
            Wave wave = format == 1 ? Wave.announce(tag.getInt("wave"), 1, center) : readWave(tag);
            data.siege = new Siege(new Siege.View(center, tag.getDouble("health"), wave,
                    tag.getInt("ticks"), stage, defenders, tag.getInt("deployed")));
        }
        return data;
    }

    private static Wave readWave(CompoundTag tag) {
        var groups = new ArrayList<Wave.Group>();
        var list = tag.getList("groups", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var group = list.getCompound(i);
            groups.add(new Wave.Group(Wave.Enemy.valueOf(group.getString("enemy")), group.getInt("count"),
                    Wave.From.valueOf(group.getString("direction"))));
        }
        return new Wave(tag.getInt("wave"), tag.getInt("participants"), groups);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (!readable()) return unsupported.copy();
        tag.putInt("format", FORMAT);
        siege.view().ifPresent(view -> {
            tag.putLong("center", pos(view.center()).asLong());
            tag.putDouble("health", view.health());
            tag.putString("stage", view.stage().name());
            var defenders = new ListTag();
            view.defenders().forEach(id -> defenders.add(NbtUtils.createUUID(id)));
            tag.put("defenders", defenders);
            tag.putInt("wave", view.wave().number());
            tag.putInt("participants", view.wave().participants());
            var groups = new ListTag();
            for (var group : view.wave().groups()) {
                var saved = new CompoundTag();
                saved.putString("enemy", group.enemy().name());
                saved.putInt("count", group.count());
                saved.putString("direction", group.direction().name());
                groups.add(saved);
            }
            tag.put("groups", groups);
            tag.putInt("ticks", view.ticksLeft());
            tag.putInt("deployed", view.deployed());
        });
        return tag;
    }
}
