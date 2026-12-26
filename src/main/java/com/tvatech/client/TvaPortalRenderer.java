package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tvatech.TVATech;
import com.tvatech.entity.TvaPortalEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/**
 * Draws the animated TVA portal in 26.3's custom-geometry pipeline.
 *
 * <p>A plain white 1x1 texture gives us pure vertex colours, so the portal's
 * configured RGB drives every part of the door.</p>
 */
public class TvaPortalRenderer extends EntityRenderer<TvaPortalEntity, TvaPortalRenderer.State> {

    private static final Identifier WHITE =
            Identifier.fromNamespaceAndPath(TVATech.MODID, "textures/portal/white.png");

    public TvaPortalRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(TvaPortalEntity entity, Frustum frustum,
                                double x, double y, double z, float partialTicks) {
        // Flat doorway geometry can sit right on the edge of the view frustum.
        return entity.shouldRender(x, y, z);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TvaPortalEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.yaw = entity.getYRot();
        state.color = entity.portalColor();
        state.openAnim = entity.openAnim();
        state.closeAnim = entity.closeAnim();
        state.openTicks = entity.openTicks();
        state.closeTicks = entity.closeTicks();
        state.phase = entity.phase();
        state.phaseAge = entity.phaseAge() + partialTicks;
        state.width = entity.portalWidth();
        state.height = entity.portalHeight();
        state.age = entity.tickCount + partialTicks;
        BlockPos below = BlockPos.containing(entity.getX(), entity.getY() - 0.1, entity.getZ());
        state.grounded = !entity.level().getBlockState(below).getCollisionShape(entity.level(), below).isEmpty();
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector,
                       CameraRenderState camera) {
        float camX = (float) (camera.pos.x - state.x);
        float camY = (float) (camera.pos.y - state.y);
        float camZ = (float) (camera.pos.z - state.z);
        // The pane writes depth, so nothing behind it is drawn over it later.
        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(WHITE),
                (p, buffer) -> draw(state, p, buffer, camX, camY, camZ, false));
        collector.order(1).submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(WHITE),
                (p, buffer) -> draw(state, p, buffer, camX, camY, camZ, true));
    }

    private static void draw(State state, PoseStack.Pose pose, VertexConsumer buffer,
                             float camX, float camY, float camZ, boolean glow) {
        TvaPortalGeometry.render(buffer, pose, state.yaw, state.color,
                        state.openAnim, state.closeAnim, state.openTicks, state.closeTicks,
                        state.phase, state.phaseAge, state.width, state.height, state.age,
                        state.grounded, camX, camY, camZ, glow);
    }

    /** Everything the geometry needs, snapshotted once per frame. */
    public static final class State extends EntityRenderState {
        float yaw;
        int color;
        int openAnim;
        int closeAnim;
        int openTicks;
        int closeTicks;
        byte phase;
        float phaseAge;
        float width;
        float height;
        float age;
        boolean grounded;
    }
}
