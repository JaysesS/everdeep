package dev.jayse.everdeep;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.core.CoreItem;
import dev.jayse.everdeep.server.BaseConstruction;
import dev.jayse.everdeep.server.SiegeServer;
import dev.jayse.everdeep.network.RewardPackets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(Everdeep.MOD_ID)
public final class Everdeep {
    public static final String MOD_ID = "everdeep";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);

    private static final DeferredBlock<CoreBlock> BASE_CORE = BLOCKS.registerBlock("base_core", CoreBlock::new,
            BlockBehaviour.Properties.of().strength(-1, 3_600_000).noLootTable()
                    .pushReaction(PushReaction.BLOCK));

    public Everdeep(IEventBus bus, Dist dist) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> RewardPackets.register(event,
                choice -> {
                    if (dist == Dist.CLIENT) dev.jayse.everdeep.client.RewardScreen.update(choice);
                }));
        ITEMS.registerItem("base_core", properties -> new CoreItem(properties.stacksTo(1), BASE_CORE));
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BaseConstruction.register(bus);
        new SiegeServer(bus, MOD_ID);
    }
}
