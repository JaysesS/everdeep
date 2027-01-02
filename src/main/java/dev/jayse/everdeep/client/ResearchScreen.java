package dev.jayse.everdeep.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.network.ResearchPackets;
import dev.jayse.everdeep.network.ResearchPackets.Menu;
import dev.jayse.everdeep.network.ResearchPackets.Request;
import dev.jayse.everdeep.siege.Research;
import dev.jayse.everdeep.siege.Research.Branch;
import dev.jayse.everdeep.siege.Research.Technology;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class ResearchScreen extends Screen {
    private static KeyMapping research;
    private Menu menu;
    private int submitted;

    private ResearchScreen(Menu menu) {
        super(Component.translatable("everdeep.research.title"));
        this.menu = menu;
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        research = new KeyMapping("key.everdeep.research", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.gameplay");
        event.register(research);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        while (research.consumeClick()) {
            if (client.screen == null && client.player != null) PacketDistributor.sendToServer(Request.OPEN);
        }
    }

    public static void update(Menu menu) {
        var client = Minecraft.getInstance();
        if (client.screen instanceof ResearchScreen screen) {
            var previous = screen.menu;
            screen.menu = menu;
            if (previous.revision() != menu.revision()) screen.submitted = 0;
            if (previous.revision() != menu.revision() || previous.points() != menu.points()
                    || !previous.access().equals(menu.access())) screen.rebuildWidgets();
        } else if (menu.show() && client.player != null && client.screen == null) {
            client.setScreen(new ResearchScreen(menu));
        }
    }

    @Override
    protected void init() {
        int x = width / 2;
        if (!menu.showTree()) {
            addRenderableWidget(Button.builder(Component.translatable("everdeep.research.yes"), b -> vote(true))
                    .bounds(x - 109, height / 2 + 23, 104, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("everdeep.research.no"), b -> vote(false))
                    .bounds(x + 5, height / 2 + 23, 104, 20).build());
            return;
        }
        for (var branch : Branch.values()) {
            technology(branch.first(), x - 151, row(branch));
            technology(branch.second(), x + 3, row(branch));
        }
    }

    private int row(Branch branch) {
        return height / 2 - 54 + branch.ordinal() * 35;
    }

    private void technology(Technology technology, int x, int y) {
        var price = cost(technology);
        var label = menu.learned().contains(technology.name())
                ? Component.translatable("everdeep.research.known", price) : price;
        var button = Button.builder(label, b -> PacketDistributor.sendToServer(menu.propose(technology)))
                .bounds(x, y, 148, 20);
        var missing = menu.missing(technology);
        if (!missing.isEmpty()) {
            var names = Component.empty();
            for (var requirement : missing) {
                if (!names.getSiblings().isEmpty()) names.append(", ");
                names.append(Component.translatable(ResearchPackets.title(requirement)));
            }
            button.tooltip(Tooltip.create(Component.translatable("everdeep.research.missing", names)));
        } else button.tooltip(Tooltip.create(label));
        addRenderableWidget(button.build()).active = menu.available(technology);
    }

    private Component cost(Technology technology) {
        return Component.translatable("everdeep.research.cost", Component.translatable(ResearchPackets.title(technology)),
                technology.price());
    }

    private void vote(boolean support) {
        var request = menu.vote(support, submitted);
        submitted = request.number();
        PacketDistributor.sendToServer(request);
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partialTick) {
        super.render(graphics, x, y, partialTick);
        int middle = width / 2;
        int top = height / 2 - (menu.showTree() ? 110 : 85);
        var heading = menu.showTree() && menu.ballot().seconds() > 0
                ? Component.translatable("everdeep.research.pending",
                        Component.translatable(ResearchPackets.title(Technology.valueOf(menu.ballot().target()))),
                        menu.ballot().seconds()) : title;
        graphics.drawCenteredString(font, heading, middle, top, 0xffdf91);
        graphics.drawCenteredString(font, Component.translatable("everdeep.research.points", menu.points()),
                middle, top + 13, 0x65edc5);
        var ballot = menu.ballot();
        if (menu.showTree()) {
            graphics.drawCenteredString(font, Component.translatable(ResearchPackets.accessKey(menu.access())),
                    middle, top + 26, menu.access().equals(Research.Access.ALLOWED.name()) ? 0xeeeeee : 0xffb981);
            for (var branch : Branch.values()) {
                graphics.drawCenteredString(font, Component.translatable(ResearchPackets.branchTitle(branch)),
                        middle, row(branch) - 11, 0xffdf91);
            }
        } else {
            graphics.drawCenteredString(font, cost(Technology.valueOf(ballot.target())), middle, top + 51, 0xffdf91);
            graphics.drawCenteredString(font, Component.translatable("everdeep.research.majority"), middle, top + 69, 0xeeeeee);
            graphics.drawCenteredString(font, Component.translatable("everdeep.reward.time", ballot.seconds()),
                    middle, top + 86, 0xffffff);
            if (ballot.answer() != 0) {
                graphics.drawCenteredString(font, "✓", middle - 57 * ballot.answer(), top + 133, 0x65edc5);
            }
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
