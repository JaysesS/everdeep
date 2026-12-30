package dev.jayse.everdeep.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.core.CoreItem;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid = Everdeep.MOD_ID, value = Dist.CLIENT)
public final class CorePreview {
    private static final CoreInput INPUT = new CoreInput();

    @SubscribeEvent
    public static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) return;
        var game = Minecraft.getInstance();
        var player = game.player;
        if (player == null) return;
        boolean usingCore = game.hitResult instanceof BlockHitResult hit
                && player.level().getBlockState(hit.getBlockPos()).getBlock() instanceof CoreBlock;
        boolean coreItem = player.getItemInHand(event.getHand()).getItem() instanceof CoreItem;
        if (!usingCore && !coreItem) return;
        boolean shift = game.options.keyShift.isDown();
        boolean sneaking = player.isShiftKeyDown();
        boolean handsEmpty = player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
        boolean allowed = coreItem ? INPUT.allowUse(shift, sneaking) : INPUT.allowBlockUse(handsEmpty, shift, sneaking);
        if (!allowed) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void afterInput(ClientTickEvent.Post event) {
        if (!Minecraft.getInstance().options.keyUse.isDown()) INPUT.release();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null || player.level().dimension() != Level.OVERWORLD) return;
        for (var stack : player.getHandSlots()) {
            if (!(stack.getItem() instanceof CoreItem)) continue;
            var target = CoreItem.preview(stack, player);
            if (target == null) continue;
            var center = target.center();

            var relative = new Vec3(center.x() + 0.5, center.y() + 0.5, center.z() + 0.5).subtract(event.getCamera().getPosition());
            var pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(relative.x, relative.y, relative.z);
            var buffers = minecraft.renderBuffers().bufferSource();
            var lines = buffers.getBuffer(RenderType.lines());
            LevelRenderer.renderLineBox(pose, lines, new AABB(-1.5, -0.5, -1.5, 1.5, 0.5, 1.5),
                    1, 0.65f, 0.2f, 1);
            for (int angle = 0; angle < 180; angle += 15) {
                circle(pose.last(), lines, Vec3.ZERO, horizontal(angle), new Vec3(0, 1, 0));
            }
            for (int angle = -75; angle <= 75; angle += 15) {
                double radius = Math.cos(Math.toRadians(angle));
                circle(pose.last(), lines, new Vec3(0, Math.sin(Math.toRadians(angle)), 0),
                        new Vec3(radius, 0, 0), new Vec3(0, 0, radius));
            }
            buffers.endBatch(RenderType.lines());
            pose.popPose();
        }
    }

    private static Vec3 horizontal(int degrees) {
        double angle = Math.toRadians(degrees);
        return new Vec3(Math.cos(angle), 0, Math.sin(angle));
    }

    private static void circle(PoseStack.Pose pose, VertexConsumer lines, Vec3 origin, Vec3 u, Vec3 v) {
        Vec3 previous = origin.add(u).scale(Siege.BASE_RADIUS);
        for (int degrees = 5; degrees <= 360; degrees += 5) {
            var direction = horizontal(degrees);
            var next = origin.add(u.scale(direction.x)).add(v.scale(direction.z)).scale(Siege.BASE_RADIUS);
            var normal = next.subtract(previous).normalize();
            vertex(pose, lines, previous, normal);
            vertex(pose, lines, next, normal);
            previous = next;
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer lines, Vec3 point, Vec3 normal) {
        lines.addVertex(pose, (float) point.x, (float) point.y, (float) point.z)
                .setColor(70, 245, 210, 200)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }
}
