package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.client.spear.SpearPoses.Pose;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

/**
 * The third-person arms of a sampled spear pose (plan 2 section 5): what one call of {@link SpearAnim}'s {@code ArmPose} transformer
 * does to the model's arms and body. Only model parts and a {@link Pose}, so the headless check drives it the way the game does.
 *
 * <p>The game's {@code HumanoidModel.setupAnim} (21.1.249) calls the arm-pose code of only the using arm while an item is in use, and
 * of both arms otherwise, the other arm first. So while the spear is drawn - the javelin's pointing arm, Sky Slam's second raised arm -
 * the main arm's call poses the other arm as well, in the order the game would have.</p>
 */
public final class SpearRig {
    private SpearRig() {
    }

    /**
     * One transformer call for {@code arm}. {@code mainArm} is the entity's main arm, {@code using} whether it is using an item now
     * (the game then calls only the using arm), {@code offEmpty} whether its off hand is empty (the game lowers an arm that holds
     * something: the ITEM pose).
     */
    public static void apply(ModelPart rightArm, ModelPart leftArm, ModelPart body, HumanoidArm arm, HumanoidArm mainArm, boolean using, boolean offEmpty, Pose p) {
        if (arm == mainArm) {
            if (using && p.get(SpearPoses.OFF) > 0.0F) {
                HumanoidArm other = arm.getOpposite();
                otherArm(other == HumanoidArm.RIGHT ? rightArm : leftArm, other, offEmpty, p);
            }
            mainArm(rightArm, leftArm, body, arm, p);
        } else {
            otherArm(arm == HumanoidArm.RIGHT ? rightArm : leftArm, arm, offEmpty, p);
        }
    }

    /** The arm that holds the spear, and the body's turn and the arms' pivot for a sweep. */
    private static void mainArm(ModelPart rightArm, ModelPart leftArm, ModelPart body, HumanoidArm arm, Pose p) {
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        ModelPart part = arm == HumanoidArm.RIGHT ? rightArm : leftArm;
        // a ModelPart turns Z * Y * X: X first, about the shoulder's side axis, so an arm swung over the shoulder (X near -pi) turns the
        // item's frame over and the blade points back. The raised arm of the charge is abduction (ARM_Z, about the forward axis), which
        // keeps the blade forward: SpearPoses.bladeDir applies these three in this order
        part.xRot = part.xRot * p.get(SpearPoses.WALK) + p.get(SpearPoses.ARM_X);
        // the same sign as the body's turn and vanilla's own swing: positive swings a right arm out to the right, as the sweep's
        // wind-up does (+0.9, the body +0.25), before the slash across the body (-0.9, the body -0.35)
        part.yRot = side * p.get(SpearPoses.ARM_Y);
        part.zRot = side * p.get(SpearPoses.ARM_Z);
        float turn = side * p.get(SpearPoses.BODY_YAW);
        if (turn != 0.0F) {
            // the arms swing about the body's turn, as vanilla's own attack animation has them
            body.yRot = turn;
            rightArm.z = Mth.sin(turn) * 5.0F;
            rightArm.x = -Mth.cos(turn) * 5.0F;
            leftArm.z = -Mth.sin(turn) * 5.0F;
            leftArm.x = Mth.cos(turn) * 5.0F;
            part.yRot += turn;
            ModelPart other = arm == HumanoidArm.RIGHT ? leftArm : rightArm;
            other.yRot += turn;
        }
    }

    /**
     * The other arm: from what vanilla would give it (its walking swing, halved and lowered a little for an item: the ITEM pose) to the
     * beat's, by the beat's weight; positive OFF_Y turns the arm in across the body, towards what it points at.
     */
    private static void otherArm(ModelPart part, HumanoidArm arm, boolean offEmpty, Pose p) {
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        float vanillaX = offEmpty ? part.xRot : part.xRot * 0.5F - (float) Math.PI / 10.0F;
        part.xRot = SpearPoses.offArm(p, SpearPoses.OFF_X, vanillaX);
        part.yRot = -side * SpearPoses.offArm(p, SpearPoses.OFF_Y, -side * part.yRot);
        part.zRot = part.zRot * (1.0F - Mth.clamp(p.get(SpearPoses.OFF), 0.0F, 1.0F));
    }
}
