package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.network.RewardPackets.Choice;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class RewardScreen extends Screen {
    private static final int FIRST_ROW = -38;
    private static final int ROW_HEIGHT = 37;
    private static final RewardInput INPUT = new RewardInput();
    private Choice choice;

    private RewardScreen(Choice choice) {
        super(choice.round() == 0 ? Component.translatable("everdeep.reward.title", choice.wave())
                : Component.translatable("everdeep.permanent.title", choice.round(), choice.total()));
        this.choice = choice;
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        INPUT.clear();
    }

    public static void update(Choice choice) {
        var client = Minecraft.getInstance();
        INPUT.receive(choice);
        if (client.screen instanceof RewardScreen screen && screen.choice.ballot() == choice.ballot()) {
            if (choice.options().isEmpty()) client.setScreen(null);
            else if (screen.choice.round() != choice.round()) client.setScreen(new RewardScreen(choice));
            else screen.choice = choice;
        } else if (choice.shouldShow(client.screen == null && client.player != null
                && client.player.isAlive() && !client.player.isRemoved(), INPUT.dismissed())) {
            client.setScreen(new RewardScreen(choice));
        }
    }

    @Override
    public void onClose() {
        INPUT.dismiss();
        super.onClose();
    }

    @Override
    protected void init() {
        for (int i = 0; i < choice.options().size(); i++) {
            int index = i;
            var label = Component.translatable(choice.title(i));
            addRenderableWidget(Button.builder(label,
                    button -> PacketDistributor.sendToServer(INPUT.submit(choice, index)))
                    .bounds(width / 2 - 112, height / 2 + FIRST_ROW + i * ROW_HEIGHT, 224, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partialTick) {
        super.render(graphics, x, y, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 87, 0xffdf91);
        graphics.drawCenteredString(font, Component.translatable(choice.round() == 0
                        ? "everdeep.reward.duration" : "everdeep.permanent.duration"),
                width / 2, height / 2 - 72, 0xcccccc);
        graphics.drawCenteredString(font, Component.translatable("everdeep.reward.time", choice.seconds()),
                width / 2, height / 2 - 57, 0xffffff);
        for (int i = 0; i < choice.options().size(); i++) {
            graphics.drawCenteredString(font, Component.translatable(choice.description(i)), width / 2,
                    height / 2 + FIRST_ROW + i * ROW_HEIGHT + 23, 0xeeeeee);
        }
        if (choice.selected() >= 0) {
            graphics.drawString(font, "✓", width / 2 - 126,
                    height / 2 + FIRST_ROW + 6 + choice.selected() * ROW_HEIGHT, 0x65edc5);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
