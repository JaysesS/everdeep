package dev.jayse.everdeep.client;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.waves.BreachGolem;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

final class BreachGolemModel extends HierarchicalModel<BreachGolem> {
    static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            Everdeep.MOD_ID, "textures/entity/breach_golem.png");
    private final ModelPart root;

    BreachGolemModel(ModelPart root) {
        this.root = root;
    }

    static LayerDefinition layer() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-6, 0, -4.5F, 12, 14, 9)
                .texOffs(44, 12).addBox(-3, 3, -5.5F, 6, 6, 1), PartPose.ZERO);
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 24).addBox(-4, -7, -4, 8, 8, 8)
                .texOffs(53, 26).addBox(-5, -6, -2, 1, 5, 4)
                .texOffs(53, 26).addBox(4, -6, -2, 1, 5, 4), PartPose.offset(0, 0, -1));
        for (int side : new int[]{-1, 1}) {
            String name = side < 0 ? "right" : "left";
            root.addOrReplaceChild(name + "_arm", CubeListBuilder.create()
                    .texOffs(32, 24).addBox(-2, -2, -2.5F, 4, 15, 5)
                    .texOffs(42, 0).addBox(-2.5F, -3, -3, 5, 5, 6)
                    .texOffs(26, 46).addBox(-2.5F, 7, -4, 5, 7, 8), PartPose.offset(side * 8.5F, 3, 0));
            root.addOrReplaceChild(name + "_leg", CubeListBuilder.create()
                    .texOffs(0, 41).addBox(-2.5F, 0, -4, 5, 10, 7), PartPose.offset(side * 3, 14, 0));
        }
        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(BreachGolem golem, float stride, float movement, float age, float yaw, float pitch) {
        var head = root.getChild("head");
        head.yRot = yaw * Mth.DEG_TO_RAD;
        head.xRot = pitch * Mth.DEG_TO_RAD;
        float step = Mth.cos(stride * 0.66F) * movement;
        root.getChild("left_leg").xRot = -step;
        root.getChild("right_leg").xRot = step;
        root.getChild("left_arm").xRot = step * 0.6F;
        root.getChild("right_arm").xRot = -step * 0.6F - Mth.sin(attackTime * Mth.PI) * 1.8F;
    }
}
