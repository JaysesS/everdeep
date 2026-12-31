package dev.jayse.everdeep.gear;

import com.mojang.serialization.Codec;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Jetpack;
import java.util.List;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.neoforged.neoforge.common.MutableDataComponentHolder;

// Replace the registry lookup with local indices. The component types and their codecs are the mod's.
public final class JetpackStack implements MutableDataComponentHolder {
    private static final List<DataComponentType<?>> TYPES = List.of(JetpackItem.SPENT, JetpackItem.HALF_TICK);
    private static final Codec<DataComponentMap> CODEC = DataComponentMap.makeCodec(
            Codec.STRING.xmap(id -> TYPES.get(Integer.parseInt(id)), type -> Integer.toString(TYPES.indexOf(type))));
    private final PatchedDataComponentMap components = new PatchedDataComponentMap(DataComponentMap.EMPTY);
    private GearRarity rarity = GearRarity.COMMON;

    @Override public DataComponentMap getComponents() { return components; }
    @Override public <T> T set(DataComponentType<? super T> key, T value) { return components.set(key, value); }
    @Override public <T> T remove(DataComponentType<? extends T> key) { return components.remove(key); }
    @Override public void applyComponents(DataComponentPatch patch) { components.applyPatch(patch); }
    @Override public void applyComponents(DataComponentMap changes) { components.setAll(changes); }

    public Jetpack charge() { return JetpackItem.read(this, rarity); }

    public CompoundTag store() {
        var tag = new CompoundTag();
        tag.putString("id", "everdeep:jetpack");
        tag.put("everdeep:gear_rarity", GearItem.RARITY.encodeStart(NbtOps.INSTANCE, rarity).getOrThrow());
        tag.put("components", CODEC.encodeStart(NbtOps.INSTANCE, components).getOrThrow());
        return tag;
    }

    public static JetpackStack load(CompoundTag tag) {
        var stack = new JetpackStack();
        stack.rarity = GearResources.tableFor("everdeep:jetpack").rarity(tag);
        stack.applyComponents(CODEC.parse(NbtOps.INSTANCE, tag.get("components")).getOrThrow());
        return stack;
    }
}
