package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class HandDrillOverlay {
    private static final Line action = new Line();
    private static final Line result = new Line();

    private static final class Line {
        Component text;
        int ticks;

        void show(Component message) {
            text = message;
            ticks = 40;
        }

        void tick() {
            if (ticks > 0 && --ticks == 0) text = null;
        }
    }

    @SubscribeEvent
    public static void receive(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay() || !(event.getMessage().getContents() instanceof TranslatableContents text)) return;
        switch (text.getKey()) {
            case "everdeep.hand_drill.start", "everdeep.hand_drill.blocked" -> action.show(event.getMessage());
            case "everdeep.hand_drill.result" -> result.show(event.getMessage());
            default -> { return; }
        }
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        action.tick();
        result.tick();
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        action.text = null;
        result.text = null;
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "hand_drill"),
                (graphics, delta) -> render(graphics));
    }

    private static void render(GuiGraphics graphics) {
        if (action.text == null && result.text == null) return;
        var game = Minecraft.getInstance();
        if (game.options.hideGui || game.player == null) return;
        int x = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2 + 14;
        draw((message, offset) -> graphics.drawCenteredString(game.font, message, x, y + offset,
                offset == 0 ? 0xFFBD73 : 0xFFFFFF));
    }

    static void draw(BiConsumer<Component, Integer> line) {
        if (action.text != null) line.accept(action.text, 0);
        if (result.text != null) line.accept(result.text, 11);
    }
}
