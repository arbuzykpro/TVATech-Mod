package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tvatech.TVATech;
import com.tvatech.entity.LoomEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Draws the rings and threads of a running Temporal Loom, on 1.21.x. */
public class LoomRenderer extends EntityRenderer<LoomEntity> {

    private static final ResourceLocation WHITE =
            ResourceLocation.fromNamespaceAndPath(TVATech.MODID, "textures/portal/white.png");

    public LoomRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(LoomEntity entity, Frustum frustum, double x, double y, double z) {
        return frustum.isVisible(entity.getBoundingBox().inflate(20.0)) && entity.distanceToSqr(x, y, z) < 96 * 96;
    }

    @Override
    public ResourceLocation getTextureLocation(LoomEntity entity) {
        return WHITE;
    }

    @Override
    public void render(LoomEntity entity, float yaw, float partialTicks,
                       PoseStack pose, MultiBufferSource buffers, int packedLight) {
        Vec3 eye = entityRenderDispatcher.camera.getPosition().subtract(entity.getPosition(partialTicks));
        LoomGeometry.draw(buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE)), pose.last(),
                entity.tickCount + partialTicks, entity.load() / 100.0F, (float) eye.x, (float) eye.y, (float) eye.z);
    }
}
