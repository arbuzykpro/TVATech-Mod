package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tvatech.entity.TvaPerson;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** Draws the staff and the variants, on 26.3. */
public class PersonRenderer extends MobRenderer<TvaPerson, PersonModel.State, PersonModel> {

    private final PersonModel wide;
    private final PersonModel slim;

    public PersonRenderer(EntityRendererProvider.Context context) {
        super(context, new PersonModel(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
        wide = model;
        slim = new PersonModel(context.bakeLayer(ModelLayers.PLAYER_SLIM));
        addLayer(new HumanoidArmorLayer<>(this,
                ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), PersonModel::new),
                context.getEquipmentRenderer()));
        addLayer(new ItemInHandLayer<>(this));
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
    public PersonModel.State createRenderState() {
        return new PersonModel.State();
    }

    @Override
    public void extractRenderState(TvaPerson person, PersonModel.State own, float partialTicks) {
        super.extractRenderState(person, own, partialTicks);
        HumanoidMobRenderer.extractHumanoidRenderState(person, own, partialTicks, itemModelResolver);
        PlayerSkin skin = borrowed(person);
        own.texture = skin != null ? skin.body().texturePath() : PersonLooks.texture(person.role(), person.look());
        own.role = person.role();
        own.sitting = person.isSitting();
        own.dazed = person.isDazed();
        own.cuffed = person.isCuffed();
        own.thin = skin != null && skin.model() == PlayerModelType.SLIM;
        own.id = person.getId();
        own.isPassenger = own.sitting || own.dazed;
        if (own.dazed) {
            own.xRot = 28.0F + (float) Math.sin(own.ageInTicks * 0.12F) * 6.0F;
            own.yRot = (float) Math.sin(own.ageInTicks * 0.09F) * 14.0F;
        }
    }

    @Override
    public Identifier getTextureLocation(PersonModel.State state) {
        return state.texture;
    }

    @Override
    public void submit(PersonModel.State own, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        model = own.thin ? slim : wide;
        pose.pushPose();
        if (own.sitting || own.dazed) {
            // The sitting pose bends at the hip, so the whole body has to come down.
            pose.translate(0.0F, PersonLooks.SEAT, 0.0F);
        }
        super.submit(own, pose, collector, camera);
        pose.popPose();
    }
}
