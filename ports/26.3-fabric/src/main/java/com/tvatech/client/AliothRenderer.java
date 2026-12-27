package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tvatech.TVATech;
import com.tvatech.entity.AliothEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/** Draws Alioth, on 26.3. */
public class AliothRenderer extends EntityRenderer<AliothEntity, AliothRenderer.State> {

    private static final Identifier WHITE =
            Identifier.fromNamespaceAndPath(TVATech.MODID, "textures/portal/white.png");
    private static final Identifier SMOKE =
            Identifier.fromNamespaceAndPath(TVATech.MODID, "textures/entity/alioth.png");

    public AliothRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(AliothEntity entity, Frustum frustum,
                                double x, double y, double z, float partialTicks) {
        return frustum.isVisible(entity.getBoundingBox().inflate(18.0));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(AliothEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.age = entity.tickCount + partialTicks;
        state.yaw = entity.getYRot();
        state.hunger = entity.hunger() / 100.0F;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        float x = (float) (camera.pos.x - state.x);
        float y = (float) (camera.pos.y - state.y);
        float z = (float) (camera.pos.z - state.z);
        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(SMOKE), (p, buffer) ->
                AliothGeometry.smoke(buffer, p, state.yaw, state.age, state.hunger, x, y, z));
        collector.order(1).submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(WHITE), (p, buffer) ->
                AliothGeometry.face(buffer, p, state.yaw, state.age, state.hunger));
    }

    /** Everything the geometry needs, snapshotted once per frame. */
    public static final class State extends EntityRenderState {
        float age;
        float yaw;
        float hunger;
    }
}
