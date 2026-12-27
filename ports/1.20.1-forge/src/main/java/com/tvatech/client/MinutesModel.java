package com.tvatech.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tvatech.TVATech;
import com.tvatech.entity.MinutesEntity;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

import java.util.Set;

/**
 * Miss Minutes: a round cartoon clock with arms, legs and big shiny eyes.
 *
 * <p>Built the vanilla way round (facing -Z, Y pointing down, feet at zero) and
 * drawn at {@link #SCALE}. Her hands run on the world clock.</p>
 */
public class MinutesModel extends Model {

    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
            new ResourceLocation(TVATech.MODID, "minutes"), "main");

    /** 64x64: face and back discs on top, plain swatches for the limbs below. */
    public static final ResourceLocation TEXTURE =
            new ResourceLocation(TVATech.MODID, "textures/entity/minutes.png");

    /** Blocks per model unit, on top of the usual 1/16. */
    public static final float SCALE = 0.62F;

    private static final int RIM_PIECES = 16;
    private static final float RIM_RADIUS = 7.6F;
    /** How the arms hang when she is not waving. */
    private static final float ARM_REST = 0.75F;

    private final ModelPart root;
    private final ModelPart leftEye;
    private final ModelPart rightEye;
    private final ModelPart hourHand;
    private final ModelPart minuteHand;
    private final ModelPart leftArm;
    private final ModelPart rightArm;
    private final ModelPart leftLeg;
    private final ModelPart rightLeg;

    public MinutesModel(ModelPart baked) {
        // Translucent: the hologram look lives in the texture's alpha plus the
        // renderer's breathing vertex colour.
        super(RenderType::entityTranslucent);
        this.root = baked;
        ModelPart body = baked.getChild("body");
        this.leftEye = body.getChild("leftEye");
        this.rightEye = body.getChild("rightEye");
        this.hourHand = body.getChild("hourHand");
        this.minuteHand = body.getChild("minuteHand");
        this.leftArm = body.getChild("leftArm");
        this.rightArm = body.getChild("rightArm");
        this.leftLeg = baked.getChild("leftLeg");
        this.rightLeg = baked.getChild("rightLeg");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // The face and the back are single planes; the rim closes the gap.
        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create()
                        .texOffs(0, 0)
                        .addBox(-8.0F, -8.0F, -1.25F, 16.0F, 16.0F, 0.0F, Set.of(Direction.NORTH))
                        .addBox(-8.0F, -8.0F, 1.25F, 16.0F, 16.0F, 0.0F, Set.of(Direction.SOUTH)),
                PartPose.offset(0.0F, -13.5F, 0.0F));
        float length = (float) (2.0 * (RIM_RADIUS + 0.4F) * Math.tan(Math.PI / RIM_PIECES));
        for (int i = 0; i < RIM_PIECES; i++) {
            float angle = (float) (i * Math.PI * 2.0 / RIM_PIECES);
            body.addOrReplaceChild("rim" + i,
                    CubeListBuilder.create().texOffs(16, 16)
                            .addBox(-length / 2.0F, -RIM_RADIUS - 0.4F, -1.2F, length, 1.6F, 2.4F),
                    PartPose.rotation(0.0F, 0.0F, angle));
        }

        // Eyes: flat, just in front of the face, squashed for a blink.
        for (int side = -1; side <= 1; side += 2) {
            body.addOrReplaceChild(side < 0 ? "leftEye" : "rightEye",
                    CubeListBuilder.create().texOffs(0, 24)
                            .addBox(-1.5F, -2.0F, 0.0F, 3.0F, 4.0F, 0.0F, Set.of(Direction.NORTH)),
                    PartPose.offset(2.6F * side, -1.2F, -1.5F));
        }

        // The clock hands, pivoting at the centre and reaching up.
        body.addOrReplaceChild("hourHand",
                CubeListBuilder.create().texOffs(8, 24)
                        .addBox(-0.4F, -3.2F, -0.15F, 0.8F, 3.6F, 0.2F),
                PartPose.offset(0.0F, 0.0F, -1.6F));
        body.addOrReplaceChild("minuteHand",
                CubeListBuilder.create().texOffs(8, 24)
                        .addBox(-0.3F, -4.9F, -0.15F, 0.6F, 5.3F, 0.2F),
                PartPose.offset(0.0F, 0.0F, -1.85F));

        // Arms in white gloves, legs in orange shoes.
        for (int side = -1; side <= 1; side += 2) {
            body.addOrReplaceChild(side < 0 ? "leftArm" : "rightArm",
                    CubeListBuilder.create()
                            .texOffs(0, 16).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 5.0F, 1.0F)
                            .texOffs(8, 16).addBox(-1.1F, 4.6F, -1.0F, 2.2F, 2.4F, 2.0F),
                    PartPose.offsetAndRotation(7.6F * side, 1.0F, 0.0F, 0.0F, 0.0F, -ARM_REST * side));
            root.addOrReplaceChild(side < 0 ? "leftLeg" : "rightLeg",
                    CubeListBuilder.create()
                            .texOffs(0, 16).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 5.0F, 1.0F)
                            .texOffs(16, 24).addBox(-1.3F, 4.4F, -2.6F, 2.6F, 1.8F, 3.6F),
                    PartPose.offset(2.7F * side, -6.2F, 0.0F));
        }

        return LayerDefinition.create(mesh, 32, 32);
    }

    /** Points every normal at the sky, where the game's fixed lights are brightest. */
    private record Unshaded(VertexConsumer out) implements VertexConsumer {
        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            out.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            out.color(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            out.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            out.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            out.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            out.normal(0.0F, 1.0F, 0.0F);
            return this;
        }

        @Override
        public void endVertex() {
            out.endVertex();
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
            out.defaultColor(red, green, blue, alpha);
        }

        @Override
        public void unsetDefaultColor() {
            out.unsetDefaultColor();
        }
    }

    /** Clock hands to the world time; a blink; a wave when the agent said hi. */
    public void setupAnim(MinutesEntity entity, long dayTime, float ageTicks) {
        long timeOfDay = dayTime % 24000L;
        double hour24 = (timeOfDay / 1000.0 + 6.0) % 24.0; // 0 ticks = 06:00
        double minutes = (timeOfDay % 1000) / 1000.0 * 60.0;

        double hourAngle = ((hour24 % 12.0) + minutes / 60.0) / 12.0 * Math.PI * 2.0;
        double minuteAngle = (minutes / 60.0) * Math.PI * 2.0;

        hourHand.zRot = (float) hourAngle;
        minuteHand.zRot = (float) minuteAngle;

        // Arms and legs swing a little as she floats; saying hi lifts one glove.
        float swing = (float) Math.sin(ageTicks * 0.09F);
        leftArm.zRot = ARM_REST + swing * 0.12F;
        rightArm.zRot = entity.isWaving()
                ? -2.5F + (float) Math.sin(ageTicks * 0.55F) * 0.35F
                : -ARM_REST - swing * 0.12F;
        leftLeg.xRot = swing * 0.22F;
        rightLeg.xRot = -swing * 0.22F;

        // A blink every few seconds.
        boolean blinking = ((int) (ageTicks * 0.5) % 90) < 3;
        float eyeScale = blinking ? 0.15F : 1.0F;
        leftEye.yScale = eyeScale;
        rightEye.yScale = eyeScale;
    }

    /** She is made of light, so every side of her is drawn fully lit. */
    @Override
    public void renderToBuffer(com.mojang.blaze3d.vertex.PoseStack poseStack,
                               VertexConsumer buffer,
                               int light, int overlay,
                               float red, float green, float blue, float alpha) {
        root.render(poseStack, new Unshaded(buffer), light, overlay, red, green, blue, alpha);
    }
}
