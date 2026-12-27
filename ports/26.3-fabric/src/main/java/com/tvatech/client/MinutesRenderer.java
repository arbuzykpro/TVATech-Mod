package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.tvatech.entity.MinutesEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/**
 * Draws Miss Minutes on 26.3: a clock-hologram. She faces her agent, bobs,
 * blinks, keeps her hands on the world time, ignores the room's lighting and
 * loses signal for a blink every so often.
 */
public class MinutesRenderer extends EntityRenderer<MinutesEntity, MinutesRenderer.State> {

    private static final int FULL_BRIGHT = 0xF000F0;

    private final MinutesModel model = new MinutesModel();

    public MinutesRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(MinutesEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.yaw = entity.getYRot(partialTicks);
        state.waving = entity.isWaving();
        state.dayTime = entity.level().getOverworldClockTime();
        state.age = entity.tickCount + partialTicks;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        float age = state.age;
        float yaw = state.yaw;
        boolean waving = state.waving;
        long dayTime = state.dayTime;

        pose.pushPose();
        pose.rotateDegrees(Axis.YP, 180.0F - yaw);
        // A slow bob and a lazy sway, plus a sideways shudder on a glitch.
        pose.translate(0.0F, Mth.sin(age * 0.09F) * 0.04F, 0.0F);
        pose.rotateDegrees(Axis.ZP, Mth.sin(age * 0.05F) * 3.0F);
        float glitch = glitchStrength(age);
        if (glitch > 0.0F) {
            pose.translate(Mth.sin(age * 37.0F) * 0.03F * glitch, 0.0F, 0.0F);
        }
        // Models are built upside down and facing backwards, as vanilla's are.
        pose.scale(-MinutesModel.SCALE, -MinutesModel.SCALE, MinutesModel.SCALE);

        int color = projectionAlpha(age) << 24 | 0xFFFFFF;
        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(MinutesModel.TEXTURE), (p, buffer) -> {
            PoseStack own = new PoseStack();
            own.last().set(p);
            model.setupAnim(waving, dayTime, age);
            model.render(own, buffer, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
        });
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }

    /** What the picture needs, copied once per frame. */
    public static final class State extends EntityRenderState {
        float yaw;
        float age;
        long dayTime;
        boolean waving;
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
