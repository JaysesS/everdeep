package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Construction;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;

final class ConstructionStorage implements IAttachmentSerializer<ListTag, Construction> {
    @Override
    public Construction read(IAttachmentHolder holder, ListTag tag, HolderLookup.Provider provider) {
        var marks = new Construction();
        var seen = new HashSet<Long>();
        for (int i = 0; i < tag.size(); i++) {
            var entry = tag.getCompound(i);
            if (!entry.contains("pos", Tag.TAG_LONG)) continue;
            long packed = entry.getLong("pos");
            var pos = BlockPos.of(packed);
            if (holder instanceof ChunkAccess chunk && !chunk.getPos().equals(new ChunkPos(pos))) continue;
            if (!seen.add(packed)) marks.replaced(SiegeData.cell(pos));
            else if (!entry.getString("block").isEmpty()) marks.placed(SiegeData.cell(pos), entry.getString("block"));
        }
        return marks;
    }

    @Override
    public ListTag write(Construction marks, HolderLookup.Provider provider) {
        var saved = new ListTag();
        marks.snapshot().forEach((pos, block) -> {
            var entry = new CompoundTag();
            entry.putLong("pos", SiegeData.pos(pos).asLong());
            entry.putString("block", block);
            saved.add(entry);
        });
        return saved.isEmpty() ? null : saved;
    }
}
