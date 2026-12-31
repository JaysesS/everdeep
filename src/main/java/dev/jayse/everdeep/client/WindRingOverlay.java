package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.gear.WindRing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class WindRingOverlay {
    private static final ResourceLocation ICON =
            ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "textures/item/wind_ring.png");

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "wind_ring"),
                (graphics, delta) -> render(graphics));
    }

    private static void render(GuiGraphics graphics) {
        var game = Minecraft.getInstance();
        if (game.player == null || game.options.hideGui) return;
        int percent = WindRing.visiblePercent(game.player.getAttribute(Attributes.MOVEMENT_SPEED));
        if (percent == 0) return;
        var text = "+" + percent + "%";
        int right = graphics.guiWidth() - 6;
        int left = right - game.font.width(text) - 25;
        int y = graphics.guiHeight() - 94;
        graphics.fill(left - 1, y - 1, right + 1, y + 18, 0xff625d70);
        graphics.fill(left, y, right, y + 17, 0xe0241a22);
        graphics.blit(ICON, left + 1, y, 0, 0, 16, 16, 16, 16);
        graphics.drawString(game.font, text, left + 20, y + 5, 0xff8adbc1);
    }
}
