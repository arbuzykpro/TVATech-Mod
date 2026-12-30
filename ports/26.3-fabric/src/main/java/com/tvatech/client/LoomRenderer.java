package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tvatech.TVATech;
import com.tvatech.entity.LoomEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/** Draws a running Temporal Loom's rings, on 26.3. */
public class LoomRenderer extends EntityRenderer<LoomEntity, LoomRenderer.State> {

    private static final Identifier WHITE =
            Identifier.fromNamespaceAndPath(TVATech.MODID, "textures/portal/white.png");

    public LoomRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(LoomEntity entity, Frustum frustum,
                                double x, double y, double z, float partialTicks) {
        return frustum.isVisible(entity.getBoundingBox().inflate(20.0)) && entity.distanceToSqr(x, y, z) < 96 * 96;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(LoomEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.age = entity.tickCount + partialTicks;
        state.load = entity.load() / 100.0F;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        float x = (float) (camera.pos.x - state.x);
        float y = (float) (camera.pos.y - state.y);
        float z = (float) (camera.pos.z - state.z);
        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(WHITE), (p, buffer) ->
                LoomGeometry.draw(buffer, p, state.age, state.load, x, y, z));
    }

    /** Everything the geometry needs, snapshotted once per frame. */
    public static final class State extends EntityRenderState {
        float age;
        float load;
    }
}
