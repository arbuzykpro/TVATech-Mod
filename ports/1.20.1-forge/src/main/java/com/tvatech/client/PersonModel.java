package com.tvatech.client;

import com.tvatech.entity.TvaPerson;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;

/** A player's body that can also sit at a desk, see stars, or have its hands cuffed. */
public class PersonModel extends PlayerModel<TvaPerson> {

    public PersonModel(ModelPart root, boolean slim) {
        super(root, slim);
    }

    @Override
    public void setupAnim(TvaPerson person, float walk, float walkSpeed, float age, float headYaw, float headPitch) {
        riding = person.isSitting() || person.isDazed();
        if (person.isDazed()) {
            headPitch = 28.0F + (float) Math.sin(age * 0.12F) * 6.0F;
            headYaw = (float) Math.sin(age * 0.09F) * 14.0F;
        }
        super.setupAnim(person, walk, walkSpeed, age, headYaw, headPitch);
        if (person.isCuffed()) {
            rightArm.xRot = -0.75F;
            leftArm.xRot = -0.75F;
            rightArm.yRot = -0.45F;
            leftArm.yRot = 0.45F;
            rightArm.zRot = 0.0F;
            leftArm.zRot = 0.0F;
        } else if (person.isSitting() && person.role() == TvaPerson.CLERK) {
            // Typing, more or less.
            rightArm.xRot = -0.95F + (float) Math.sin(age * 0.55F + person.getId()) * 0.07F;
            leftArm.xRot = -0.95F + (float) Math.cos(age * 0.47F + person.getId()) * 0.07F;
        }
        rightSleeve.copyFrom(rightArm);
        leftSleeve.copyFrom(leftArm);
    }
}
