package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.StoragePackets.Receipt;
import dev.jayse.everdeep.network.StoragePackets.Take;
import dev.jayse.everdeep.network.StoragePackets.Update;
import java.math.BigInteger;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

public final class StorageScreen extends Screen {
    private static final int PAGE_SIZE = 5;
    private final UUID token;
    private final Map<String, BigInteger> stock = new HashMap<>();
    private long next;
    private int page;
    private boolean changed;
    private Component status = Component.translatable("everdeep.storage.take");

    private StorageScreen(Update update) {
        super(Component.translatable("everdeep.storage.title"));
        this.token = update.token();
        update.apply(stock);
    }

    public static void update(Update update) {
        var client = Minecraft.getInstance();
        if (update.open() && client.screen == null && client.player != null && client.player.isAlive()) {
            client.setScreen(new StorageScreen(update));
        }
        if (client.screen instanceof StorageScreen screen && screen.token.equals(update.token())) {
            if (update.closed()) client.setScreen(null);
            else if (!update.open()) {
                update.apply(screen.stock);
                screen.changed = true;
            }
        } else if (update.open()) {
            cancel(update.token());
        }
    }

    public static void received(Receipt receipt) {
        if (Minecraft.getInstance().screen instanceof StorageScreen screen && screen.token.equals(receipt.token())) {
            screen.status = receipt.count() == 0 ? Component.translatable("everdeep.storage.unavailable")
                    : Component.translatable("everdeep.storage.received", name(receipt.item()), receipt.count());
        }
    }

    private static void cancel(UUID token) {
        if (Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new Take(token, 0, ""));
        }
    }

    @Override
    public void removed() {
        cancel(token);
        super.removed();
    }

    private static String name(String id) {
        var key = ResourceLocation.tryParse(id);
        if (key == null) return id;
        return BuiltInRegistries.ITEM.getOptional(key).map(item -> item.getDescription().getString()).orElse(id);
    }

    private int lastPage() {
        return Math.max(0, (stock.size() - 1) / PAGE_SIZE);
    }

    @Override
    protected void init() {
        changed = false;
        page = Math.min(page, lastPage());
        var items = stock.keySet().stream().sorted(Comparator.comparing(StorageScreen::name).thenComparing(id -> id))
                .skip((long) page * PAGE_SIZE).limit(PAGE_SIZE).toList();
        int y = height / 2 - 56;
        for (var id : items) {
            var text = Component.literal(name(id) + " × " + stock.get(id));
            addRenderableWidget(Button.builder(text, button ->
                    PacketDistributor.sendToServer(new Take(token, next++, id)))
                    .bounds(width / 2 - 124, y, 248, 20).tooltip(Tooltip.create(text)).build());
            y += 23;
        }
        if (lastPage() > 0) {
            addRenderableWidget(Button.builder(Component.literal("‹"), button -> {
                page--;
                rebuildWidgets();
            }).bounds(width / 2 - 124, height / 2 + 64, 45, 20).build()).active = page > 0;
            addRenderableWidget(Button.builder(Component.literal("›"), button -> {
                page++;
                rebuildWidgets();
            }).bounds(width / 2 + 79, height / 2 + 64, 45, 20).build()).active = page < lastPage();
        }
    }

    @Override
    public void tick() {
        if (changed) rebuildWidgets();
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partialTick) {
        super.render(graphics, x, y, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 88, 0xffdf91);
        graphics.drawCenteredString(font, status, width / 2, height / 2 - 72, 0xffffff);
        if (stock.isEmpty()) graphics.drawCenteredString(font, Component.translatable("everdeep.storage.empty"),
                width / 2, height / 2, 0xdddddd);
        if (lastPage() > 0) graphics.drawCenteredString(font, (page + 1) + " / " + (lastPage() + 1),
                width / 2, height / 2 + 70, 0xffffff);
    }

    @Override public boolean isPauseScreen() { return false; }
}
