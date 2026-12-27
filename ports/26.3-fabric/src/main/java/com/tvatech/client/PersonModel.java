package com.tvatech.client;

import com.tvatech.entity.TvaPerson;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * A player's body that can also sit at a desk, see stars, or have its hands cuffed, on 26.3.
 *
 * <p>It must not use {@code AvatarRenderState}: the game hands every state of that kind to its
 * own player renderer, and everybody would look like Steve.</p>
 */
public class PersonModel extends HumanoidModel<PersonModel.State> {

    public PersonModel(ModelPart root) {
        super(root, RenderTypes::entityTranslucent);
    }

    /** What the pose needs, copied once per frame. */
    public static final class State extends HumanoidRenderState {
        Identifier texture;
        int id;
        int role;
        boolean sitting;
        boolean dazed;
        boolean cuffed;
        boolean thin;
    }

    @Override
    public void setupAnim(State person) {
        super.setupAnim(person);
        float age = person.ageInTicks;
        if (person.cuffed) {
            rightArm.xRot = -0.75F;
            leftArm.xRot = -0.75F;
            rightArm.yRot = -0.45F;
            leftArm.yRot = 0.45F;
            rightArm.zRot = 0.0F;
            leftArm.zRot = 0.0F;
        } else if (person.sitting && person.role == TvaPerson.CLERK) {
            // Typing, more or less.
            rightArm.xRot = -0.95F + (float) Math.sin(age * 0.55F + person.id) * 0.07F;
            leftArm.xRot = -0.95F + (float) Math.cos(age * 0.47F + person.id) * 0.07F;
        }
    }
}
