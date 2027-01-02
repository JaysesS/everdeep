package dev.jayse.everdeep;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.core.CoreItem;
import dev.jayse.everdeep.gear.ArtifactItem;
import dev.jayse.everdeep.gear.AutoDrillItem;
import dev.jayse.everdeep.gear.BagItem;
import dev.jayse.everdeep.gear.BagMenu;
import dev.jayse.everdeep.gear.GearItem;
import dev.jayse.everdeep.gear.GearUpgrade;
import dev.jayse.everdeep.gear.HandDrillItem;
import dev.jayse.everdeep.gear.JetpackItem;
import dev.jayse.everdeep.gear.LavaCoolerItem;
import dev.jayse.everdeep.gear.PermanentRecipe;
import dev.jayse.everdeep.gear.WeaponItem;
import dev.jayse.everdeep.network.CreativeMove;
import dev.jayse.everdeep.network.CreativePickup;
import dev.jayse.everdeep.network.GolemSignal;
import dev.jayse.everdeep.network.JetpackPackets;
import dev.jayse.everdeep.network.MiningSignal;
import dev.jayse.everdeep.network.StoragePackets;
import dev.jayse.everdeep.server.AutoDrillBlock;
import dev.jayse.everdeep.server.BaseConstruction;
import dev.jayse.everdeep.server.CoreStorage;
import dev.jayse.everdeep.server.MiningGate;
import dev.jayse.everdeep.server.PusherBlock;
import dev.jayse.everdeep.server.SiegeServer;
import dev.jayse.everdeep.server.TurretHopper;
import dev.jayse.everdeep.server.WeaponBlock;
import dev.jayse.everdeep.network.RepairPackets;
import dev.jayse.everdeep.network.ResearchPackets;
import dev.jayse.everdeep.network.RewardPackets;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Weapon;
import dev.jayse.everdeep.waves.BreachGolem;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(Everdeep.MOD_ID)
public final class Everdeep {
    public static final String MOD_ID = "everdeep";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GearRarity>> GEAR_RARITY =
            COMPONENTS.registerComponentType("gear_rarity", builder -> builder.persistent(GearItem.RARITY));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> DRILL_FUEL =
            COMPONENTS.registerComponentType("drill_fuel", builder -> builder.persistent(AutoDrillItem.FUEL));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> COOLER_USES =
            COMPONENTS.registerComponentType("cooler_uses", builder -> builder.persistent(LavaCoolerItem.USES));
    public static final DeferredHolder<MenuType<?>, MenuType<ChestMenu>> BAG_MENU =
            MENUS.register("bag", () -> IMenuTypeExtension.create(BagMenu::fromNetwork));
    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<GearUpgrade>> BAG_UPGRADE =
            RECIPES.register("bag_upgrade", () -> new SimpleCraftingRecipeSerializer<>(GearUpgrade::new));
    public static final DeferredHolder<RecipeSerializer<?>, PermanentRecipe.Serializer> PERMANENT_SHAPELESS =
            RECIPES.register("permanent_shapeless", PermanentRecipe.Serializer::new);

    public static final DeferredHolder<EntityType<?>, EntityType<BreachGolem>> BREACH_GOLEM = ENTITIES.register(
            "breach_golem", id -> EntityType.Builder.of(BreachGolem::new, MobCategory.MONSTER)
                    .sized(1.375F, 1.96875F).eyeHeight(1.6875F).clientTrackingRange(10).build(id.toString()));

    private static final DeferredBlock<CoreBlock> BASE_CORE = BLOCKS.registerBlock("base_core", CoreBlock::new,
            BlockBehaviour.Properties.of().strength(-1, 3_600_000).noLootTable()
                    .pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<Block> SIEGE_SUPPORT = BLOCKS.registerBlock("siege_support", Block::new,
            BlockBehaviour.Properties.of().strength(1, 4).noLootTable().pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<AutoDrillBlock> AUTO_DRILL = BLOCKS.registerBlock("auto_drill",
            AutoDrillBlock::new, BlockBehaviour.Properties.of().strength(3.5f, 6).noLootTable()
                    .pushReaction(PushReaction.BLOCK));

    private static final DeferredBlock<WeaponBlock> CROSSBOW_TURRET = BLOCKS.registerBlock("crossbow_turret",
            props -> new WeaponBlock(Weapon.Kind.TURRET, props),
            BlockBehaviour.Properties.of().strength(3, 6).noLootTable().noOcclusion()
                    .pushReaction(PushReaction.BLOCK));
    private static final DeferredBlock<WeaponBlock> STONE_LAUNCHER = BLOCKS.registerBlock("stone_launcher",
            props -> new WeaponBlock(Weapon.Kind.LAUNCHER, props),
            BlockBehaviour.Properties.of().strength(3, 6).noLootTable().noOcclusion()
                    .pushReaction(PushReaction.BLOCK));
    private static final DeferredBlock<PusherBlock> PISTON_PUSHER = BLOCKS.registerBlock("piston_pusher",
            PusherBlock::new, BlockBehaviour.Properties.of().strength(3, 6).noLootTable().noOcclusion()
                    .pushReaction(PushReaction.BLOCK));

    private static final DeferredBlock<MiningGate> MINING_GATE = BLOCKS.registerBlock("mining_gate",
            MiningGate::new, BlockBehaviour.Properties.of().strength(2.5f, 6).lightLevel(state -> 6));
    public static final DeferredBlock<MiningGate> RETURN_GATE = BLOCKS.registerBlock("return_gate",
            MiningGate::new, BlockBehaviour.Properties.of().strength(-1, 3_600_000).noLootTable()
                    .pushReaction(PushReaction.BLOCK).lightLevel(state -> 14));

    public Everdeep(IEventBus bus, Dist dist) {
        bus.addListener((RegisterCapabilitiesEvent event) -> TurretHopper.register(event, CROSSBOW_TURRET.get()));
        bus.addListener((RegisterPayloadHandlersEvent event) -> CreativePickup.register(event));
        bus.addListener((RegisterPayloadHandlersEvent event) -> CreativeMove.register(event));
        bus.addListener((RegisterPayloadHandlersEvent event) -> JetpackPackets.register(event, y -> {
            if (dist == Dist.CLIENT) dev.jayse.everdeep.client.JetpackControls.height(y);
        }));
        bus.addListener((RegisterPayloadHandlersEvent event) -> MiningSignal.register(event, signal -> {
            if (dist == Dist.CLIENT) dev.jayse.everdeep.client.MiningOverlay.show(signal);
        }));
        bus.addListener((RegisterPayloadHandlersEvent event) -> GolemSignal.register(event, signal -> {
            if (dist == Dist.CLIENT) dev.jayse.everdeep.client.GolemAlert.show(signal);
        }));
        bus.addListener((RegisterPayloadHandlersEvent event) -> ResearchPackets.register(event, menu -> {
            if (dist == Dist.CLIENT) dev.jayse.everdeep.client.ResearchScreen.update(menu);
        }));
        bus.addListener((RegisterPayloadHandlersEvent event) -> RewardPackets.register(event,
                choice -> {
                    if (dist == Dist.CLIENT) dev.jayse.everdeep.client.RewardScreen.update(choice);
                }));
        bus.addListener((RegisterPayloadHandlersEvent event) -> RepairPackets.register(event, menu -> {
            if (dist == Dist.CLIENT) dev.jayse.everdeep.client.RepairScreen.update(menu);
        }, receipt -> {
            if (dist == Dist.CLIENT) dev.jayse.everdeep.client.RepairScreen.received(receipt);
        }));
        bus.addListener((RegisterPayloadHandlersEvent event) -> StoragePackets.register(event, stock -> {
            if (dist == Dist.CLIENT) dev.jayse.everdeep.client.StorageScreen.update(stock);
        }, receipt -> {
            if (dist == Dist.CLIENT) dev.jayse.everdeep.client.StorageScreen.received(receipt);
        }, CoreStorage::take));
        ITEMS.registerItem("base_core", properties -> new CoreItem(properties.stacksTo(1), BASE_CORE));
        ITEMS.registerSimpleBlockItem("mining_gate", MINING_GATE);
        ITEMS.registerItem("hand_drill", HandDrillItem::new);
        ITEMS.registerItem("lava_cooler", LavaCoolerItem::new);
        ITEMS.registerItem("jetpack", JetpackItem::new);
        ITEMS.registerItem("auto_drill", properties -> new AutoDrillItem(AUTO_DRILL.get(), properties));
        ITEMS.registerItem("crossbow_turret", properties -> new WeaponItem(CROSSBOW_TURRET.get(), properties));
        ITEMS.registerItem("stone_launcher", properties -> new WeaponItem(STONE_LAUNCHER.get(), properties));
        ITEMS.registerItem("piston_pusher", properties -> new WeaponItem(PISTON_PUSHER.get(), properties));
        for (var kind : Artifacts.Kind.values()) {
            ITEMS.registerItem(kind.path(), properties -> new ArtifactItem(properties, kind));
        }
        for (var kind : Bag.Kind.values()) {
            ITEMS.registerItem(kind.path(), properties -> new BagItem(properties, kind));
        }
        COMPONENTS.register("jetpack_spent", () -> JetpackItem.SPENT);
        COMPONENTS.register("jetpack_half_tick", () -> JetpackItem.HALF_TICK);
        COMPONENTS.register(bus);
        MENUS.register(bus);
        RECIPES.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(BREACH_GOLEM.get(), BreachGolem.attributes()));
        BaseConstruction.register(bus);
        new SiegeServer(bus, MOD_ID);
    }
}
