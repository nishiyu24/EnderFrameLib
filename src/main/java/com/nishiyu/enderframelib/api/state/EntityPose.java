package com.nishiyu.enderframelib.api.state;

import org.jetbrains.annotations.ApiStatus;

/**
 * How the creature in an {@code <mc-entity>} stands: where it looks, how big it is and whether it moves. Without one it turns slowly.
 * Give it to an element of a page with {@code setEntityPose(id, pose)} of a {@code UIState} (from the server), an {@code EnderScreen}
 * or a {@code ClientSession}.
 *
 * <pre>{@code
 * state.setEntityPose("guard", EntityPose.facing(30).withScale(1.2f).asStill());
 * }</pre>
 *
 * @param yawDegrees   where it looks: 0 at the viewer, 90 to the right of the page, 180 away. Not used while it turns
 * @param pitchDegrees how far it is looked down on, from -90 (from below) to 90 (from above)
 * @param scale        how big it is, from 0.1 to 10. 1 fits into the box of the element; what sticks out of the box is cut off
 * @param turning      whether it turns slowly
 * @param still        whether nothing of it moves. The page is then not drawn again for it. Without this, the player ({@code @self})
 *                     still moves the arms and legs and changes clothes while it does not turn
 */
@ApiStatus.AvailableSince("2.0")
public record EntityPose(float yawDegrees, float pitchDegrees, float scale, boolean turning, boolean still) {
    private static final float DEFAULT_PITCH = 15f;

    /** As it is without a pose: it turns slowly. */
    public static final EntityPose TURNING = new EntityPose(0f, DEFAULT_PITCH, 1f, true, false);

    /** @throws IllegalArgumentException when a number is outside of its range */
    public EntityPose {
        if (!Float.isFinite(yawDegrees)) throw new IllegalArgumentException("the yaw is a number, not " + yawDegrees);
        if (!(pitchDegrees >= -90f && pitchDegrees <= 90f)) throw new IllegalArgumentException("the pitch is -90 to 90, not " + pitchDegrees);
        if (!(scale >= 0.1f && scale <= 10f)) throw new IllegalArgumentException("the scale is 0.1 to 10, not " + scale);
        turning &= !still;
    }

    /** Looks in one direction and does not turn. {@code 0} looks at the viewer. */
    public static EntityPose facing(float yawDegrees) { return new EntityPose(yawDegrees, DEFAULT_PITCH, 1f, false, false); }

    public EntityPose withPitch(float pitchDegrees) { return new EntityPose(yawDegrees, pitchDegrees, scale, turning, still); }

    public EntityPose withScale(float scale) { return new EntityPose(yawDegrees, pitchDegrees, scale, turning, still); }

    /** Stops every movement, also the turning. */
    public EntityPose asStill() { return new EntityPose(yawDegrees, pitchDegrees, scale, false, true); }
}
