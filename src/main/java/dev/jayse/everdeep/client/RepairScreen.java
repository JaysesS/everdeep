package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Mode;
import dev.jayse.everdeep.network.RepairPackets.Pay;
import dev.jayse.everdeep.siege.CoreRepair;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

public final class RepairScreen extends Screen {
    private Menu menu;
    private boolean submitted;

    private RepairScreen(Menu menu) {
        super(Component.translatable("everdeep.repair.title"));
        this.menu = menu;
    }

    public static void update(Menu menu) {
        var client = Minecraft.getInstance();
        if (menu.mode() != Mode.OPEN) {
            if (client.screen instanceof RepairScreen screen && screen.menu.token().equals(menu.token())) {
                if (menu.mode() == Mode.CLOSE) client.setScreen(null);
                else screen.menu = menu;
            }
            return;
        }
        if (client.screen instanceof RepairScreen current && current.menu.token().equals(menu.token())) return;
        if (client.player != null && client.player.isAlive() && client.screen == null) {
            client.setScreen(new RepairScreen(menu));
        }
        if (!(client.screen instanceof RepairScreen current && current.menu.token().equals(menu.token()))) {
            cancel(menu);
        }
    }

    private static void cancel(Menu menu) {
        if (Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new Pay(menu.token(), Pay.CANCEL));
        }
    }

    @Override
    public void removed() {
        if (!submitted) cancel(menu);
        super.removed();
    }

    @Override
    protected void init() {
        for (var payment : Payment.values()) {
            var label = Component.translatable("everdeep.repair." + payment.name().toLowerCase(Locale.ROOT),
                    payment.restores(menu.efficiency()), CoreRepair.PRICE);
            addRenderableWidget(Button.builder(label, button -> {
                submitted = true;
                PacketDistributor.sendToServer(new Pay(menu.token(), payment.ordinal()));
                minecraft.setScreen(null);
            }).bounds(width / 2 - 110, height / 2 - 28 + 24 * payment.ordinal(), 220, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partialTick) {
        super.render(graphics, x, y, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 64, 0xffdf91);
        var status = Component.translatable("everdeep.repair.status", menu.health(), menu.maximum(), menu.coins());
        graphics.drawCenteredString(font, status, width / 2, height / 2 - 48, 0xffffff);
        graphics.drawCenteredString(font, Component.translatable("everdeep.storage.hint"),
                width / 2, height / 2 + 74, 0xdddddd);
    }

    @Override public boolean isPauseScreen() { return false; }
}
