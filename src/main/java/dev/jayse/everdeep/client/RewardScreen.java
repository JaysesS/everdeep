package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.RewardPackets.Choice;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

public final class RewardScreen extends Screen {
    private static final int FIRST_ROW = -38;
    private static final int ROW_HEIGHT = 41;
    private static boolean dismissed;
    private Choice choice;
    private int submitted;

    private RewardScreen(Choice choice) {
        super(Component.translatable("everdeep.reward.title", choice.wave()));
        this.choice = choice;
    }

    public static void update(Choice choice) {
        var client = Minecraft.getInstance();
        if (choice.open()) dismissed = false;
        if (client.screen instanceof RewardScreen screen && screen.choice.ballot() == choice.ballot()) {
            if (choice.options().isEmpty()) client.setScreen(null);
            else {
                if (choice.open()) screen.submitted = 0;
                screen.choice = choice;
            }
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
            var label = Component.translatable(choice.description(i) + ".title");
            addRenderableWidget(Button.builder(label, button -> submit(index))
                    .bounds(width / 2 - 112, height / 2 + FIRST_ROW + i * ROW_HEIGHT, 224, 20).build());
        }
    }

    private void submit(int index) {
        var vote = choice.vote(index, submitted);
        submitted = vote.number();
        PacketDistributor.sendToServer(vote);
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partialTick) {
        super.render(graphics, x, y, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 87, 0xffdf91);
        graphics.drawCenteredString(font, Component.translatable("everdeep.reward.duration"),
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
