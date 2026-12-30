package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.RewardPackets.Choice;
import dev.jayse.everdeep.network.RewardPackets.Vote;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

public final class RewardScreen extends Screen {
    private static boolean dismissed;
    private Choice choice;

    private RewardScreen(Choice choice) {
        super(Component.translatable("everdeep.reward.title", choice.wave()));
        this.choice = choice;
    }

    public static void update(Choice choice) {
        var client = Minecraft.getInstance();
        if (choice.open()) dismissed = false;
        if (client.screen instanceof RewardScreen screen && screen.choice.wave() == choice.wave()) {
            if (choice.options().isEmpty()) client.setScreen(null);
            else screen.choice = choice;
        } else if (choice.shouldShow(client.screen == null && client.player != null
                && client.player.isAlive() && !client.player.isRemoved(), dismissed)) {
            client.setScreen(new RewardScreen(choice));
        }
    }

    @Override
    public void onClose() {
        dismissed = true;
        super.onClose();
    }

    @Override
    protected void init() {
        for (int i = 0; i < choice.options().size(); i++) {
            int index = i;
            var label = Component.translatable("everdeep.reward." + choice.options().get(i).toLowerCase(Locale.ROOT));
            addRenderableWidget(Button.builder(label,
                    button -> PacketDistributor.sendToServer(new Vote(choice.wave(), index)))
                    .bounds(width / 2 - 112, height / 2 - 24 + i * 25, 224, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partialTick) {
        super.render(graphics, x, y, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 60, 0xffdf91);
        graphics.drawCenteredString(font, Component.translatable("everdeep.reward.time", choice.seconds()),
                width / 2, height / 2 - 44, 0xffffff);
        if (choice.selected() >= 0) {
            graphics.drawString(font, "✓", width / 2 - 126, height / 2 - 18 + choice.selected() * 25, 0x65edc5);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
