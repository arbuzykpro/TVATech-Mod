package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tvatech.TVATech;
import com.tvatech.entity.NoodleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Draws a spaghettified player and the crack they are pulled into, on 1.21.x. */
public class NoodleRenderer extends EntityRenderer<NoodleEntity> {

    private static final ResourceLocation WHITE =
            ResourceLocation.fromNamespaceAndPath(TVATech.MODID, "textures/portal/white.png");

    public NoodleRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(NoodleEntity entity, Frustum frustum, double x, double y, double z) {
        // The strands reach well outside the entity's box.
        return entity.side() != 0 && entity.shouldRender(x, y, z);
    }

    @Override
    public ResourceLocation getTextureLocation(NoodleEntity entity) {
        return skin(entity.victim()).texture();
    }

    @Override
    public void render(NoodleEntity entity, float yaw, float partialTicks,
                       PoseStack pose, MultiBufferSource buffers, int packedLight) {
        PlayerSkin skin = skin(entity.victim());
        float age = entity.tickCount + partialTicks;
        Vec3 eye = entityRenderDispatcher.camera.getPosition().subtract(entity.getPosition(partialTicks));
        NoodleGeometry.strands(buffers.getBuffer(RenderType.entityCutoutNoCull(skin.texture())), pose.last(),
                entity.getYRot(), entity.side(), skin.model() == PlayerSkin.Model.SLIM, age, packedLight);
        NoodleGeometry.crack(buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE)), pose.last(),
                entity.getYRot(), entity.side(), age, (float) eye.x, (float) eye.z);
    }

    private static PlayerSkin skin(UUID victim) {
        var connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(victim);
        return info == null ? DefaultPlayerSkin.get(victim) : info.getSkin();
    }
}
