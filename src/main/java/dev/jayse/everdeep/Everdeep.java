package dev.jayse.everdeep;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.core.CoreItem;
import dev.jayse.everdeep.server.SiegeData;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(Everdeep.MOD_ID)
public final class Everdeep {
    public static final String MOD_ID = "everdeep";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);

    private static final DeferredBlock<CoreBlock> BASE_CORE = BLOCKS.registerBlock("base_core", CoreBlock::new,
            BlockBehaviour.Properties.of().strength(-1, 3_600_000).noLootTable()
                    .pushReaction(PushReaction.BLOCK).lightLevel(state -> 12));

    public Everdeep(IEventBus bus) {
        ITEMS.registerItem("base_core", properties -> new CoreItem(properties.stacksTo(1), BASE_CORE));
        BLOCKS.register(bus);
        ITEMS.register(bus);
        NeoForge.EVENT_BUS.addListener(SiegeData::onLogin);
    }
}
