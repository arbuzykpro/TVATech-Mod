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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Draws a spaghettified player and the crack they are pulled into, on 1.20.1. */
public class NoodleRenderer extends EntityRenderer<NoodleEntity> {

    private static final ResourceLocation WHITE =
            new ResourceLocation(TVATech.MODID, "textures/portal/white.png");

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
        return skin(entity.victim());
    }

    @Override
    public void render(NoodleEntity entity, float yaw, float partialTicks,
                       PoseStack pose, MultiBufferSource buffers, int packedLight) {
        ResourceLocation skin = skin(entity.victim());
        float age = entity.tickCount + partialTicks;
        Vec3 eye = entityRenderDispatcher.camera.getPosition().subtract(entity.getPosition(partialTicks));
        NoodleGeometry.strands(buffers.getBuffer(RenderType.entityCutoutNoCull(skin)), pose.last(),
                entity.getYRot(), entity.side(), slim(entity.victim()), age, packedLight);
        NoodleGeometry.crack(buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE)), pose.last(),
                entity.getYRot(), entity.side(), age, (float) eye.x, (float) eye.z);
    }

    private static PlayerInfo info(UUID victim) {
        var connection = Minecraft.getInstance().getConnection();
        return connection == null ? null : connection.getPlayerInfo(victim);
    }

    private static ResourceLocation skin(UUID victim) {
        PlayerInfo info = info(victim);
        return info == null ? DefaultPlayerSkin.getDefaultSkin(victim) : info.getSkinLocation();
    }

    private static boolean slim(UUID victim) {
        PlayerInfo info = info(victim);
        return "slim".equals(info == null ? DefaultPlayerSkin.getSkinModelName(victim) : info.getModelName());
    }
}
