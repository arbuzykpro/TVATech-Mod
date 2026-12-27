package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tvatech.entity.TvaPerson;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;

/** Draws the staff and the variants, on 1.21.x. */
public class PersonRenderer extends HumanoidMobRenderer<TvaPerson, PersonModel> {

    private final PersonModel wide;
    private final PersonModel slim;

    public PersonRenderer(EntityRendererProvider.Context context) {
        super(context, new PersonModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        wide = model;
        slim = new PersonModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        addLayer(new HumanoidArmorLayer<>(this,
                new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
                context.getModelManager()));
    }

    /** The face of the player this one is a copy of, while that player is online. */
    private static PlayerSkin borrowed(TvaPerson person) {
        if (person.role() != TvaPerson.DOUBLE || person.face().isEmpty()) {
            return null;
        }
        var connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(UUID.fromString(person.face()));
        return info == null ? null : info.getSkin();
    }

    @Override
    public ResourceLocation getTextureLocation(TvaPerson person) {
        PlayerSkin skin = borrowed(person);
        return skin != null ? skin.texture() : PersonLooks.texture(person.role(), person.look());
    }

    @Override
    public void render(TvaPerson person, float yaw, float partialTicks,
                       PoseStack pose, MultiBufferSource buffers, int packedLight) {
        PlayerSkin skin = borrowed(person);
        model = skin != null && skin.model() == PlayerSkin.Model.SLIM ? slim : wide;
        pose.pushPose();
        if (person.isSitting() || person.isDazed()) {
            // The sitting pose bends at the hip, so the whole body has to come down.
            pose.translate(0.0F, PersonLooks.SEAT, 0.0F);
        }
        super.render(person, yaw, partialTicks, pose, buffers, packedLight);
        pose.popPose();
    }
}
