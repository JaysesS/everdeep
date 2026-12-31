package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.gear.BagMenu;
import dev.jayse.everdeep.gear.GearItem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class BagScreen extends ContainerScreen {
    private final BagMenu bagMenu;

    private BagScreen(ChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        bagMenu = (BagMenu) menu;
    }

    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(Everdeep.BAG_MENU.get(), BagScreen::new);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        var bag = bagMenu.bag();
        var count = bagMenu.occupied() + "/" + bag.slots();
        var right = imageWidth - 8;
        var countX = right - font.width(count);
        var name = Language.getInstance().getVisualOrder(font.substrByWidth(title, countX - titleLabelX - 4));
        graphics.drawString(font, name, titleLabelX, titleLabelY, 0x404040, false);
        graphics.drawString(font, count, countX, titleLabelY, 0x404040, false);
        var rarity = GearItem.rarityName(bag.rarity());
        var x = right - font.width(rarity);
        var inventory = Language.getInstance().getVisualOrder(font.substrByWidth(playerInventoryTitle, x - inventoryLabelX - 6));
        graphics.drawString(font, inventory, inventoryLabelX, inventoryLabelY, 0x404040, false);
        graphics.fill(x - 3, inventoryLabelY - 2, right + 3, inventoryLabelY + 10, 0xff241a22);
        graphics.drawString(font, rarity, x, inventoryLabelY, 0xffffff, false);
    }
}
