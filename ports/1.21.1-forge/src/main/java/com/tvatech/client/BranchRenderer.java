package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tvatech.TVATech;
import com.tvatech.entity.BranchEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Draws a nexus event, on 1.21.x. */
public class BranchRenderer extends EntityRenderer<BranchEntity> {

    private static final ResourceLocation WHITE =
            ResourceLocation.fromNamespaceAndPath(TVATech.MODID, "textures/portal/white.png");

    public BranchRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(BranchEntity entity, Frustum frustum, double x, double y, double z) {
        return frustum.isVisible(entity.getBoundingBox().inflate(80.0, 200.0, 80.0));
    }

    @Override
    public ResourceLocation getTextureLocation(BranchEntity entity) {
        return WHITE;
    }

    @Override
    public void render(BranchEntity entity, float yaw, float partialTicks,
                       PoseStack pose, MultiBufferSource buffers, int packedLight) {
        Vec3 eye = entityRenderDispatcher.camera.getPosition().subtract(entity.getPosition(partialTicks));
        float age = entity.tickCount + partialTicks;
        BranchGeometry.draw(buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE)), pose.last(), true, age,
                entity.growth() / 100.0F, entity.mended() / 100.0F, (float) eye.x, (float) eye.y, (float) eye.z);
        BranchGeometry.draw(buffers.getBuffer(RenderType.entityTranslucent(WHITE)), pose.last(), false, age,
                entity.growth() / 100.0F, entity.mended() / 100.0F, (float) eye.x, (float) eye.y, (float) eye.z);
    }
}
