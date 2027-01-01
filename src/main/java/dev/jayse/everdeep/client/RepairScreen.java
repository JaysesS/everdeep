package dev.jayse.everdeep.client;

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
    private final ShopOrders orders;
    private boolean submitted;
    private boolean shopping;
    private final List<ItemStack> icons = new ArrayList<>();

    private RepairScreen(Menu menu) {
        super(Component.translatable("everdeep.repair.title"));
        orders = new ShopOrders(menu);
    }

    public static void update(Menu menu) {
        var client = Minecraft.getInstance();
        if (menu.mode() != Mode.OPEN) {
            if (client.screen instanceof RepairScreen screen && screen.orders.menu().token().equals(menu.token())) {
                if (menu.mode() == Mode.CLOSE) client.setScreen(null);
                else if (screen.orders.update(menu)) screen.rebuildWidgets();
            }
            return;
        }
        if (client.screen instanceof RepairScreen current && current.orders.menu().token().equals(menu.token())) return;
        if (client.player != null && client.player.isAlive() && client.screen == null) {
            client.setScreen(new RepairScreen(menu));
        }
        if (!(client.screen instanceof RepairScreen current && current.orders.menu().token().equals(menu.token()))) {
            cancel(menu);
        }
    }

    public static void received(Receipt receipt) {
        var client = Minecraft.getInstance();
        if (client.screen instanceof RepairScreen screen && screen.orders.menu().token().equals(receipt.token())) {
            screen.orders.receive(receipt, RepairScreen::message);
            if (receipt.result().closesMenu()) client.setScreen(null);
        } else message(receipt);
    }

    private static void message(Receipt receipt) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.translatable("everdeep.shop.title")
                .append(" · ").append(Component.translatable(receipt.key()))
                .append(" · ").append(Component.translatable("everdeep.shop.balance", receipt.coins())), false);
    }

    private static void cancel(Menu menu) {
        if (Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new Pay(menu.token(), Pay.CANCEL));
        }
    }

    @Override
    public void removed() {
        if (!submitted) cancel(orders.menu());
        super.removed();
    }

    @Override
    protected void init() {
        var menu = orders.menu();
        icons.clear();
        if (!menu.terms().goods().isEmpty()) {
            tab("everdeep.repair.title", false, width / 2 - 110);
            tab("everdeep.shop.title", true, width / 2 + 2);
        } else shopping = false;
        if (shopping) {
            for (var lot : orders.visible()) {
                var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(lot.item()));
                var label = Component.translatable("everdeep.shop.lot", item.getDescription(), lot.count(), lot.price());
                int y = height / 2 - 44 + 24 * icons.size();
                icons.add(new ItemStack(item));
                addRenderableWidget(Button.builder(label, button ->
                        PacketDistributor.sendToServer(orders.buy(lot)))
                        .bounds(width / 2 - 90, y, 200, 20).tooltip(Tooltip.create(label)).build());
            }
            if (orders.pageCount() > 1) {
                turn("‹", -1, width / 2 - 110, orders.page() > 0);
                turn("›", 1, width / 2 + 65, orders.page() + 1 < orders.pageCount());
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

    private void turn(String text, int step, int x, boolean enabled) {
        addRenderableWidget(Button.builder(Component.literal(text), button -> {
            orders.turn(step);
            rebuildWidgets();
        }).bounds(x, height / 2 + 52, 45, 20).build()).active = enabled;
    }

    private void tab(String key, boolean shop, int x) {
        var tab = Button.builder(Component.translatable(key), button -> {
            shopping = shop;
            rebuildWidgets();
        }).bounds(x, height / 2 - 70, 108, 20).build();
        tab.active = shopping != shop;
        addRenderableWidget(tab);
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partialTick) {
        super.render(graphics, x, y, partialTick);
        var menu = orders.menu();
        var heading = menu.terms().goods().isEmpty() ? title : Component.translatable("block.everdeep.base_core");
        graphics.drawCenteredString(font, heading, width / 2, height / 2 - 102, 0xffdf91);
        var status = Component.translatable("everdeep.repair.status", menu.health(), menu.maximum(), menu.coins());
        graphics.drawCenteredString(font, status, width / 2, height / 2 - 88, 0xffffff);
        if (shopping) {
            for (int i = 0; i < icons.size(); i++) {
                graphics.renderItem(icons.get(i), width / 2 - 110, height / 2 - 42 + 24 * i);
            }
            if (orders.pageCount() > 1) {
                graphics.drawCenteredString(font, (orders.page() + 1) + " / " + orders.pageCount(),
                        width / 2, height / 2 + 58, 0xffffff);
            }
            var receipt = orders.latest();
            var message = receipt == null ? Component.translatable("everdeep.shop.hint")
                    : Component.translatable(receipt.key());
            int color = receipt == null ? 0xdddddd : receipt.result() == Shop.Result.BOUGHT ? 0x99ff99 : 0xff9284;
            graphics.drawCenteredString(font, message, width / 2, height / 2 + 79, color);
        }
        graphics.drawCenteredString(font, Component.translatable("everdeep.storage.hint"),
                width / 2, height / 2 + 96, 0xdddddd);
    }

    @Override public boolean isPauseScreen() { return false; }
}
