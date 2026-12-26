package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tvatech.TVATech;
import com.tvatech.entity.NoodleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.UUID;

/** Draws a spaghettified player and the crack they are pulled into, on 26.3. */
public class NoodleRenderer extends EntityRenderer<NoodleEntity, NoodleRenderer.State> {

    private static final Identifier WHITE =
            Identifier.fromNamespaceAndPath(TVATech.MODID, "textures/portal/white.png");

    public NoodleRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(NoodleEntity entity, Frustum frustum,
                                double x, double y, double z, float partialTicks) {
        // The strands reach well outside the entity's box.
        return entity.side() != 0 && entity.shouldRender(x, y, z);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(NoodleEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        PlayerSkin skin = skin(entity.victim());
        state.skin = skin.body().texturePath();
        state.slim = skin.model() == PlayerModelType.SLIM;
        state.yaw = entity.getYRot();
        state.side = entity.side();
        state.age = entity.tickCount + partialTicks;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        float camX = (float) (camera.pos.x - state.x);
        float camZ = (float) (camera.pos.z - state.z);
        collector.submitCustomGeometry(pose, RenderTypes.entityCutout(state.skin), (p, buffer) ->
                NoodleGeometry.strands(buffer, p, state.yaw, state.side, state.slim, state.age, state.lightCoords));
        collector.order(1).submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(WHITE), (p, buffer) ->
                NoodleGeometry.crack(buffer, p, state.yaw, state.side, state.age, camX, camZ));
    }

    private static PlayerSkin skin(UUID victim) {
        var connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(victim);
        return info == null ? DefaultPlayerSkin.get(victim) : info.getSkin();
    }

    /** Everything the geometry needs, snapshotted once per frame. */
    public static final class State extends EntityRenderState {
        Identifier skin = WHITE;
        boolean slim;
        float yaw;
        int side = 1;
        float age;
    }
}
