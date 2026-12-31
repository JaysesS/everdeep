package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.gear.CarriedArtifacts;
import dev.jayse.everdeep.network.MiningSignal;
import dev.jayse.everdeep.siege.MiningRings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class MiningOverlay {
    private static MiningRings.Bonus bonus = new MiningRings.Bonus(0);

    public static void show(MiningSignal signal) {
        bonus = new MiningRings.Bonus(signal.percent());
    }

    static MiningRings.Bonus bonus() { return bonus; }

    static Component label() {
        return bonus.percent() == 0 ? null : Component.translatable("everdeep.mining.bonus", bonus.percent());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void predict(PlayerEvent.BreakSpeed event) {
        if (event.getEntity().level().isClientSide && event.getEntity() == Minecraft.getInstance().player) {
            CarriedArtifacts.accelerate(event, bonus());
        }
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        bonus = new MiningRings.Bonus(0);
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "mining_bonus"),
                (graphics, delta) -> render(graphics));
    }

    private static void render(GuiGraphics graphics) {
        var game = Minecraft.getInstance();
        if (game.player == null || game.options.hideGui) return;
        var text = label();
        if (text == null) return;
        int right = graphics.guiWidth() - 6;
        int left = right - game.font.width(text) - 10;
        int y = graphics.guiHeight() - 116;
        graphics.fill(left - 1, y - 1, right + 1, y + 18, 0xff625d70);
        graphics.fill(left, y, right, y + 17, 0xe0241a22);
        graphics.drawString(game.font, text, left + 5, y + 5, 0xffffda82);
    }
}
