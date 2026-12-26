package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tvatech.entity.MinutesEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import com.mojang.math.Axis;

/**
 * Draws Miss Minutes: a clock-hologram. She faces her agent, bobs on a slow
 * sine, blinks, keeps her hands on the world time - and, like any projection
 * worth the name, she is translucent, ignores the room's lighting, breathes
 * faintly, and loses signal for a blink every so often.
 */
public class MinutesRenderer extends EntityRenderer<MinutesEntity> {

    private final MinutesModel model;

    public MinutesRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = new MinutesModel(context.bakeLayer(MinutesModel.LAYER));
    }

    @Override
    public ResourceLocation getTextureLocation(MinutesEntity entity) {
        return MinutesModel.TEXTURE;
    }

    @Override
    public void render(MinutesEntity entity, float yaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int light) {
        poseStack.pushPose();
        // Body rotation by hand: this renderer does the MobRenderer twist.
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - yaw));

        // A slow bob on top of the server-side glide, so she never sits dead
        // still even when her agent stands still.
        float age = entity.tickCount + partialTick;
        poseStack.translate(0.0F, Mth.sin(age * 0.09F) * 0.04F, 0.0F);

        // A projection is never perfectly still: a lazy sway, and during a
        // signal glitch the whole picture shudders sideways for a moment.
        poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.sin(age * 0.05F) * 3.0F));
        float glitch = glitchStrength(age);
        if (glitch > 0.0F) {
            poseStack.translate(Mth.sin(age * 37.0F) * 0.03F * glitch, 0.0F, 0.0F);
        }

        // Models are built upside down and facing backwards, as vanilla's are.
        poseStack.scale(-MinutesModel.SCALE, -MinutesModel.SCALE, MinutesModel.SCALE);

        model.setupAnim(entity, entity.level().dayTime(), age);
        VertexConsumer vertices = buffer.getBuffer(RenderType.entityTranslucent(MinutesModel.TEXTURE));
        // Fullbright - she reads as light, not matter - with a breathing
        // alpha that dips through the glitches.
        int alpha = projectionAlpha(age);
        int color = net.minecraft.util.FastColor.ARGB32.color(alpha, 255, 255, 255);
        model.renderToBuffer(poseStack, vertices,
                net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, color);
        poseStack.popPose();

        super.render(entity, yaw, partialTick, poseStack, buffer, light);
    }

    /** 0-255: a soft breathing transparency with drop-outs on the glitches. */
    private static int projectionAlpha(float age) {
        float alpha = 0.90F + 0.05F * Mth.sin(age * 0.23F) + 0.03F * Mth.sin(age * 0.71F);
        alpha -= glitchStrength(age) * 0.30F;
        return (int) (Mth.clamp(alpha, 0.30F, 1.0F) * 255.0F);
    }

    /**
     * 0..1, spiking briefly a few times a minute: the hologram's signal
     * drops, the picture dims and shudders, then snaps back.
     */
    private static float glitchStrength(float age) {
        long slot = (long) (age / 53.0F);
        float phase = (age % 53.0F) / 53.0F;
        if (phase > 0.045F || ((slot * 0x9E3779B9L) >>> 33) % 3L != 0L) {
            return 0.0F;
        }
        return Mth.sin(phase / 0.045F * (float) Math.PI);
    }
}
