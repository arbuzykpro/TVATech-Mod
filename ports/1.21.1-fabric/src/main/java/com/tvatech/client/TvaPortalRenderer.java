package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tvatech.TVATech;
import com.tvatech.entity.TvaPortalEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the animated TVA portal on 1.21.x.
 *
 * <p>A plain white 1x1 texture gives us pure vertex colours, so the portal's
 * configured RGB drives every part of the door.</p>
 */
public class TvaPortalRenderer extends EntityRenderer<TvaPortalEntity> {

    private static final ResourceLocation WHITE =
            ResourceLocation.fromNamespaceAndPath(TVATech.MODID, "textures/portal/white.png");

    public TvaPortalRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(TvaPortalEntity entity, Frustum frustum,
                                double x, double y, double z) {
        // Flat doorway geometry can sit right on the edge of the view frustum.
        return entity.shouldRender(x, y, z);
    }

    @Override
    public ResourceLocation getTextureLocation(TvaPortalEntity entity) {
        return WHITE;
    }

    @Override
    public void render(TvaPortalEntity entity, float yaw, float partialTicks,
                       PoseStack pose, MultiBufferSource buffers, int packedLight) {
        super.render(entity, yaw, partialTicks, pose, buffers, packedLight);
        BlockPos below = BlockPos.containing(entity.getX(), entity.getY() - 0.1, entity.getZ());
        boolean grounded = !entity.level().getBlockState(below).getCollisionShape(entity.level(), below).isEmpty();
        Vec3 eye = entityRenderDispatcher.camera.getPosition().subtract(entity.getPosition(partialTicks));
        // The pane writes depth, so nothing behind it is drawn over it later.
        draw(entity, partialTicks, pose.last(), buffers.getBuffer(RenderType.entityTranslucent(WHITE)),
                grounded, eye, false);
        draw(entity, partialTicks, pose.last(), buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE)),
                grounded, eye, true);
    }

    private static void draw(TvaPortalEntity entity, float partialTicks, PoseStack.Pose pose,
                             VertexConsumer buffer, boolean grounded, Vec3 eye, boolean glow) {
        TvaPortalGeometry.render(buffer, pose, entity.getYRot(), entity.portalColor(),
                entity.openAnim(), entity.closeAnim(),
                entity.openTicks(), entity.closeTicks(),
                entity.phase(), (float) entity.phaseAge() + partialTicks,
                entity.portalWidth(), entity.portalHeight(),
                entity.tickCount + partialTicks, grounded,
                (float) eye.x, (float) eye.y, (float) eye.z, glow);
    }
}
