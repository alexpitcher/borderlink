package io.github.alexpitcher.borderlink.client.officer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.core.booth.Choreography;
import io.github.alexpitcher.borderlink.entity.ImmigrationOfficer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The officer: villager proportions (head with a nose, no neck) on the classic 64x64 player-skin layout, with separate arms so the
 * passport hand and the stamp hand can move on their own. UVs match {@code scripts/author/officer_skin.py}.
 *
 * <p>Model space is the usual one: +x is the entity's left, -x its right, +y down, -z forward. The right arm is the passport arm and
 * the left arm the stamp arm. The renderer sets {@link #frame} before each draw; the pose is only ever a function of it and the age.
 */
public final class OfficerModel extends EntityModel<ImmigrationOfficer> {

    public static final ModelLayerLocation LAYER = new ModelLayerLocation(new ResourceLocation(Init.MOD_ID, "immigration_officer"), "main");

    // clasped pose: both forearms forward and turned in towards the belly
    private static final float IDLE_X = -0.85F, IDLE_Y = 0.5F;
    // passport arm fully reaching out over the counter
    private static final float REACH_X = -1.0F, REACH_Y = 0.12F;
    // stamp arm over the pad, and how far it is lifted at the top of the stamping swing
    private static final float STAMP_X = -1.25F, STAMP_Y = 0.15F, RAISE = 1.1F;

    /** The pose to show; {@link Choreography#IDLE} when no inspection runs. Set by the renderer before {@code setupAnim}. */
    public Choreography.Frame frame = Choreography.IDLE;

    private final ModelPart head, body, rightArm, leftArm, rightLeg, leftLeg;

    public OfficerModel(ModelPart root) {
        this.head = root.getChild("head");
        this.body = root.getChild("body");
        this.rightArm = root.getChild("right_arm");
        this.leftArm = root.getChild("left_arm");
        this.rightLeg = root.getChild("right_leg");
        this.leftLeg = root.getChild("left_leg");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        CubeDeformation hat = new CubeDeformation(0.5F), worn = new CubeDeformation(0.25F);

        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4F, -8F, -4F, 8F, 8F, 8F), PartPose.ZERO);
        head.addOrReplaceChild("hat", CubeListBuilder.create().texOffs(32, 0).addBox(-4F, -8F, -4F, 8F, 8F, 8F, hat), PartPose.ZERO);
        head.addOrReplaceChild("nose", CubeListBuilder.create().texOffs(24, 0).addBox(-1F, -1F, -6F, 2F, 4F, 2F), PartPose.offset(0F, -3F, 0F));

        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(16, 16).addBox(-4F, 0F, -2F, 8F, 12F, 4F), PartPose.ZERO);
        body.addOrReplaceChild("jacket", CubeListBuilder.create().texOffs(16, 32).addBox(-4F, 0F, -2F, 8F, 12F, 4F, worn), PartPose.ZERO);

        PartDefinition rightArm = root.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(40, 16).addBox(-3F, -2F, -2F, 4F, 12F, 4F), PartPose.offset(-5F, 2F, 0F));
        rightArm.addOrReplaceChild("right_sleeve", CubeListBuilder.create().texOffs(40, 32).addBox(-3F, -2F, -2F, 4F, 12F, 4F, worn), PartPose.ZERO);
        PartDefinition leftArm = root.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(32, 48).addBox(-1F, -2F, -2F, 4F, 12F, 4F), PartPose.offset(5F, 2F, 0F));
        leftArm.addOrReplaceChild("left_sleeve", CubeListBuilder.create().texOffs(48, 48).addBox(-1F, -2F, -2F, 4F, 12F, 4F, worn), PartPose.ZERO);

        PartDefinition rightLeg = root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(0, 16).addBox(-2F, 0F, -2F, 4F, 12F, 4F), PartPose.offset(-2F, 12F, 0F));
        rightLeg.addOrReplaceChild("right_pants", CubeListBuilder.create().texOffs(0, 32).addBox(-2F, 0F, -2F, 4F, 12F, 4F, worn), PartPose.ZERO);
        PartDefinition leftLeg = root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(16, 48).addBox(-2F, 0F, -2F, 4F, 12F, 4F), PartPose.offset(2F, 12F, 0F));
        leftLeg.addOrReplaceChild("left_pants", CubeListBuilder.create().texOffs(0, 48).addBox(-2F, 0F, -2F, 4F, 12F, 4F, worn), PartPose.ZERO);

        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void setupAnim(ImmigrationOfficer officer, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        Choreography.Frame f = frame;
        float breath = Mth.sin(ageInTicks * 0.07F);

        head.yRot = Mth.clamp(netHeadYaw, -60F, 60F) * Mth.DEG_TO_RAD;
        head.xRot = Mth.clamp(headPitch, -30F, 30F) * Mth.DEG_TO_RAD * 0.6F + f.lookDown() * 0.7F + breath * 0.01F;
        body.xRot = 0F;
        rightLeg.xRot = leftLeg.xRot = 0F;
        rightLeg.yRot = leftLeg.yRot = 0F;

        // idle: hands clasped over the belly, rising and falling a little with the breath
        float idleX = IDLE_X + breath * 0.025F;

        // passport arm (the officer's right, -x): the reach swings it out over the counter and un-clasps it
        rightArm.xRot = Mth.lerp(f.reach(), idleX, REACH_X);
        rightArm.yRot = -Mth.lerp(f.reach(), IDLE_Y, REACH_Y);
        rightArm.zRot = 0F;

        // stamp arm (the officer's left, +x): engage brings it over the pad, raise lifts it and slams it down at the impact
        leftArm.xRot = Mth.lerp(f.engage(), idleX, STAMP_X) - RAISE * f.raise();
        leftArm.yRot = Mth.lerp(f.engage(), IDLE_Y, STAMP_Y);
        leftArm.zRot = 0F;
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, float r, float g, float b, float a) {
        head.render(pose, buffer, light, overlay, r, g, b, a);
        body.render(pose, buffer, light, overlay, r, g, b, a);
        rightArm.render(pose, buffer, light, overlay, r, g, b, a);
        leftArm.render(pose, buffer, light, overlay, r, g, b, a);
        rightLeg.render(pose, buffer, light, overlay, r, g, b, a);
        leftLeg.render(pose, buffer, light, overlay, r, g, b, a);
    }
}
