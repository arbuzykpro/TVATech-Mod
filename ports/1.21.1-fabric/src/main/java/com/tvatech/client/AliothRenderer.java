package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tvatech.TVATech;
import com.tvatech.entity.AliothEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Draws Alioth, on 1.21.x. */
public class AliothRenderer extends EntityRenderer<AliothEntity> {

    private static final ResourceLocation WHITE =
            ResourceLocation.fromNamespaceAndPath(TVATech.MODID, "textures/portal/white.png");
    private static final ResourceLocation SMOKE =
            ResourceLocation.fromNamespaceAndPath(TVATech.MODID, "textures/entity/alioth.png");

    public AliothRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(AliothEntity entity, Frustum frustum, double x, double y, double z) {
        return frustum.isVisible(entity.getBoundingBox().inflate(18.0));
    }

    @Override
    public ResourceLocation getTextureLocation(AliothEntity entity) {
        return SMOKE;
    }

    @Override
    public void render(AliothEntity entity, float yaw, float partialTicks,
                       PoseStack pose, MultiBufferSource buffers, int packedLight) {
        Vec3 eye = entityRenderDispatcher.camera.getPosition().subtract(entity.getPosition(partialTicks));
        float age = entity.tickCount + partialTicks;
        float hunger = entity.hunger() / 100.0F;
        // Writes depth, unlike the emissive type, so it hides what is behind it, glass included.
        AliothGeometry.smoke(buffers.getBuffer(RenderType.entityTranslucent(SMOKE)), pose.last(),
                entity.getYRot(), age, hunger, (float) eye.x, (float) eye.y, (float) eye.z);
        AliothGeometry.face(buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE)), pose.last(),
                entity.getYRot(), age, hunger);
    }
}
