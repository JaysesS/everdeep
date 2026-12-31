package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.gear.JetpackItem;
import dev.jayse.everdeep.network.JetpackPackets.Input;
import dev.jayse.everdeep.siege.Jetpack;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class JetpackControls {
    private static final JetpackControls local = new JetpackControls();
    private boolean held;

    private static Jetpack worn(Player player) {
        var chest = player.getItemBySlot(EquipmentSlot.CHEST);
        return chest.getItem() instanceof JetpackItem ? JetpackItem.read(chest) : null;
    }

    @SubscribeEvent
    public static void input(MovementInputUpdateEvent event) {
        var player = event.getEntity();
        boolean airborne = player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isSleeping()
                && !player.getAbilities().flying && !player.onGround() && !player.isInLiquid() && !player.isFallFlying();
        local.update(worn(player), event.getInput().jumping, airborne, PacketDistributor::sendToServer);
    }

    void update(Jetpack pack, boolean jump, boolean airborne, Consumer<Input> send) {
        boolean next = jump && airborne && pack != null && pack.remaining() > 0;
        if (held || next) send.accept(new Input(next));
        held = next;
    }

    public static void height(double y) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        if (y > player.getY()) player.resetFallDistance();
        player.setPos(player.getX(), y, player.getZ());
        player.setDeltaMovement(player.getDeltaMovement().multiply(1, 0, 1));
        player.setOnGround(false);
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        local.held = false;
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "jetpack"),
                (graphics, delta) -> render(graphics));
    }

    private static void render(GuiGraphics graphics) {
        var game = Minecraft.getInstance();
        if (game.player == null || game.options.hideGui) return;
        var pack = worn(game.player);
        if (pack == null) return;
        var time = JetpackItem.time(pack);
        int right = graphics.guiWidth() - 6;
        int left = right - game.font.width(time) - 10;
        int y = graphics.guiHeight() - 72;
        graphics.fill(left - 1, y - 1, right + 1, y + 18, 0xff625d70);
        graphics.fill(left, y, right, y + 17, 0xe0241a22);
        graphics.fill(left, y, left + 2, y + 17, 0xffb87341);
        graphics.drawString(game.font, time, left + 6, y + 4, pack.remaining() == 0 ? 0xffbd73 : 0xffffff);
        int length = (right - left - 6) * pack.remaining() / pack.capacity();
        graphics.fill(left + 4, y + 14, left + 4 + length, y + 16, 0xff8adbc1);
    }
}
