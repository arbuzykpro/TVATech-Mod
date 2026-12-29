package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tvatech.TVATech;
import com.tvatech.entity.BranchEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/** Draws a nexus event, on 26.3. */
public class BranchRenderer extends EntityRenderer<BranchEntity, BranchRenderer.State> {

    private static final Identifier WHITE =
            Identifier.fromNamespaceAndPath(TVATech.MODID, "textures/portal/white.png");

    public BranchRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(BranchEntity entity, Frustum frustum,
                                double x, double y, double z, float partialTicks) {
        return frustum.isVisible(entity.getBoundingBox().inflate(80.0, 200.0, 80.0));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(BranchEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.age = entity.tickCount + partialTicks;
        state.growth = entity.growth() / 100.0F;
        state.mended = entity.mended() / 100.0F;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        float x = (float) (camera.pos.x - state.x);
        float y = (float) (camera.pos.y - state.y);
        float z = (float) (camera.pos.z - state.z);
        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(WHITE), (p, buffer) ->
                BranchGeometry.draw(buffer, p, true, state.age, state.growth, state.mended, x, y, z));
        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(WHITE), (p, buffer) ->
                BranchGeometry.draw(buffer, p, false, state.age, state.growth, state.mended, x, y, z));
    }

    /** Everything the geometry needs, snapshotted once per frame. */
    public static final class State extends EntityRenderState {
        float age;
        float growth;
        float mended;
    }
}
