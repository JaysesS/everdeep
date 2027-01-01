package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.RepairPackets.Buy;
import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Mode;
import dev.jayse.everdeep.network.RepairPackets.Pay;
import dev.jayse.everdeep.network.RepairPackets.Receipt;
import dev.jayse.everdeep.siege.CoreRepair;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
import dev.jayse.everdeep.siege.Shop;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public final class RepairScreen extends Screen {
    private Menu menu;
    private boolean submitted;
    private boolean shopping;
    private long nextPurchase;
    private Receipt receipt;
    private final List<ItemStack> icons = new ArrayList<>();

    private RepairScreen(Menu menu) {
        super(Component.translatable("everdeep.repair.title"));
        this.menu = menu;
    }

    public static void update(Menu menu) {
        var client = Minecraft.getInstance();
        if (menu.mode() != Mode.OPEN) {
            if (client.screen instanceof RepairScreen screen && screen.menu.token().equals(menu.token())) {
                if (menu.mode() == Mode.CLOSE) client.setScreen(null);
                else {
                    boolean changed = !screen.menu.terms().equals(menu.terms());
                    if (screen.menu.coins() != menu.coins()) screen.receipt = null;
                    screen.menu = menu;
                    if (changed) screen.rebuildWidgets();
                }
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

    public static void received(Receipt receipt) {
        var client = Minecraft.getInstance();
        if (client.screen instanceof RepairScreen screen && screen.menu.token().equals(receipt.token())) {
            if (receipt.number() != screen.nextPurchase - 1) return;
            if (receipt.result() == Shop.Result.CLOSED) client.setScreen(null);
            else screen.receipt = receipt;
        }
        if (client.screen == null && client.player != null && receipt.result() == Shop.Result.CLOSED) {
            client.player.displayClientMessage(Component.translatable(receipt.key()), true);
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
        icons.clear();
        if (!menu.terms().goods().isEmpty()) {
            tab("everdeep.repair.title", false, width / 2 - 110);
            tab("everdeep.shop.title", true, width / 2 + 2);
        } else shopping = false;
        if (shopping) {
            for (var lot : menu.terms().goods()) {
                var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(lot.item()));
                var label = Component.translatable("everdeep.shop.lot", item.getDescription(), lot.count(), lot.price());
                int y = height / 2 - 28 + 24 * icons.size();
                icons.add(new ItemStack(item));
                addRenderableWidget(Button.builder(label, button ->
                        PacketDistributor.sendToServer(new Buy(menu.token(), nextPurchase++, lot.item())))
                        .bounds(width / 2 - 90, y, 200, 20).tooltip(Tooltip.create(label)).build());
            }
            return;
        }
        for (var payment : Payment.values()) {
            var label = Component.translatable("everdeep.repair." + payment.name().toLowerCase(Locale.ROOT),
                    payment.restores(menu.terms().efficiency()), CoreRepair.PRICE);
            addRenderableWidget(Button.builder(label, button -> {
                submitted = true;
                PacketDistributor.sendToServer(new Pay(menu.token(), payment.ordinal()));
                minecraft.setScreen(null);
            }).bounds(width / 2 - 110, height / 2 - 28 + 24 * payment.ordinal(), 220, 20).build());
        }
    }

    private void tab(String key, boolean shop, int x) {
        var tab = Button.builder(Component.translatable(key), button -> {
            shopping = shop;
            rebuildWidgets();
        }).bounds(x, height / 2 - 56, 108, 20).build();
        tab.active = shopping != shop;
        addRenderableWidget(tab);
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partialTick) {
        super.render(graphics, x, y, partialTick);
        var heading = menu.terms().goods().isEmpty() ? title : Component.translatable("block.everdeep.base_core");
        graphics.drawCenteredString(font, heading, width / 2, height / 2 - 94, 0xffdf91);
        var status = Component.translatable("everdeep.repair.status", menu.health(), menu.maximum(), menu.coins());
        graphics.drawCenteredString(font, status, width / 2, height / 2 - 78, 0xffffff);
        if (shopping) {
            for (int i = 0; i < icons.size(); i++) {
                graphics.renderItem(icons.get(i), width / 2 - 110, height / 2 - 26 + 24 * i);
            }
            var message = receipt == null ? Component.translatable("everdeep.shop.hint")
                    : Component.translatable(receipt.key(), receipt.coins());
            int color = receipt == null ? 0xdddddd : receipt.result() == Shop.Result.BOUGHT ? 0x99ff99 : 0xff9284;
            graphics.drawCenteredString(font, message, width / 2, height / 2 + 74, color);
        }
        graphics.drawCenteredString(font, Component.translatable("everdeep.storage.hint"),
                width / 2, height / 2 + 92, 0xdddddd);
    }

    @Override public boolean isPauseScreen() { return false; }
}
