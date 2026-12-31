package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.waves.BreachGolem;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class BreachGolemRenderer extends MobRenderer<BreachGolem, BreachGolemModel> {
    private static final ModelLayerLocation LAYER = new ModelLayerLocation(
            ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "breach_golem"), "main");

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(LAYER, BreachGolemModel::layer);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Everdeep.BREACH_GOLEM.get(), BreachGolemRenderer::new);
    }

    private BreachGolemRenderer(EntityRendererProvider.Context context) {
        super(context, new BreachGolemModel(context.bakeLayer(LAYER)), 0.68F);
    }

    @Override
    public ResourceLocation getTextureLocation(BreachGolem golem) {
        return BreachGolemModel.TEXTURE;
    }
}
