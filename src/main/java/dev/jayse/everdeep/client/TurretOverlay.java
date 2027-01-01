package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import net.minecraft.client.Minecraft;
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
public final class TurretOverlay {
    private static Component shot;
    private static int ticks;

    @SubscribeEvent
    public static void receive(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay() || !(event.getMessage().getContents() instanceof TranslatableContents text)
                || !isWeaponMessage(text.getKey())) return;
        event.setCanceled(true);
        shot = event.getMessage();
        ticks = 40;
    }

    private static boolean isWeaponMessage(String key) {
        return switch (key) {
            case "everdeep.turret.shot", "everdeep.launcher.shot", "everdeep.weapon.blocked", "everdeep.weapon.miss" -> true;
            default -> false;
        };
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (ticks > 0 && --ticks == 0) shot = null;
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        shot = null;
        ticks = 0;
    }

    static Component line() { return shot; }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "turret"),
                (graphics, delta) -> {
                    var game = Minecraft.getInstance();
                    if (line() == null || game.options.hideGui || game.player == null) return;
                    int y = 12;
                    for (var row : game.font.split(line(), graphics.guiWidth() - 12)) {
                        graphics.drawString(game.font, row, 6, y, 0xFFBD73);
                        y += game.font.lineHeight;
                    }
                });
    }
}
