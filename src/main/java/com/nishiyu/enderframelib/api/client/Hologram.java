package com.nishiyu.enderframelib.api.client;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;

/**
 * A page that floats in the world without a block ({@link Surfaces#hologram}). It is drawn at full brightness.
 *
 * @param sessionId    the session to show
 * @param center       the center of the page in the world
 * @param widthBlocks  the width in blocks
 * @param heightBlocks the height in blocks
 * @param yawDegrees   the turn around the vertical axis. 0 faces south (+Z). Not used by a billboard
 * @param billboard    whether it always turns to the camera, around the vertical axis only
 * @param maxDistance  it is not drawn farther away than this, in blocks
 * @param interactive  whether players can aim at it and click
 */
@ApiStatus.AvailableSince("2.0")
public record Hologram(String sessionId, Vec3 center, float widthBlocks, float heightBlocks,
                       float yawDegrees, boolean billboard, double maxDistance, boolean interactive) {

    /** Faces south, is drawn up to 32 blocks away and cannot be clicked. */
    public static Hologram at(String sessionId, Vec3 center, float widthBlocks, float heightBlocks) {
        return new Hologram(sessionId, center, widthBlocks, heightBlocks, 0f, false, 32.0, false);
    }

    public Hologram asBillboard() {
        return new Hologram(sessionId, center, widthBlocks, heightBlocks, yawDegrees, true, maxDistance, interactive);
    }

    public Hologram withYaw(float yawDegrees) {
        return new Hologram(sessionId, center, widthBlocks, heightBlocks, yawDegrees, false, maxDistance, interactive);
    }

    public Hologram withMaxDistance(double maxDistance) {
        return new Hologram(sessionId, center, widthBlocks, heightBlocks, yawDegrees, billboard, maxDistance, interactive);
    }

    /** Lets players aim at it and click, as on a menu. Only where no block is in front of it. */
    public Hologram asInteractive() {
        return new Hologram(sessionId, center, widthBlocks, heightBlocks, yawDegrees, billboard, maxDistance, true);
    }
}
