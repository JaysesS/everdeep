package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.network.GolemSignal;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class GolemAlert {
    private static GolemSignal current = GolemSignal.CLEAR;
    private static int received;

    public static void show(GolemSignal signal) {
        current = signal;
        received = Minecraft.getInstance().gui.getGuiTicks();
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        current = GolemSignal.CLEAR;
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "golem_alert"),
                (graphics, delta) -> render(graphics));
    }

    static List<Component> lines(GolemSignal signal, int elapsed) {
        return switch (signal.state()) {
            case CLEAR -> List.of();
            case IMPACT -> elapsed < 20 ? List.of(Component.translatable("everdeep.golem.pulse")) : List.of();
            case WARNING -> List.of(Component.translatable("everdeep.golem.warning"),
                    Component.translatable("everdeep.golem.status", signal.health(), signal.coins(), signal.remaining()));
        };
    }

    private static void render(GuiGraphics graphics) {
        if (current.state() == GolemSignal.State.CLEAR) return;
        var game = Minecraft.getInstance();
        if (game.options.hideGui || game.player == null) return;
        var lines = lines(current, game.gui.getGuiTicks() - received);
        if (lines.isEmpty()) {
            current = GolemSignal.CLEAR;
            return;
        }
        int center = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2 - 48;
        int width = lines.stream().mapToInt(game.font::width).max().orElseThrow() / 2 + 6;
        graphics.fill(center - width, y - 4, center + width, y + lines.size() * 11 + 1, 0xD51B1716);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawCenteredString(game.font, lines.get(i), center, y + 11 * i, i == 0 ? 0xFFBD73 : 0xFFFFFF);
        }
    }
}
