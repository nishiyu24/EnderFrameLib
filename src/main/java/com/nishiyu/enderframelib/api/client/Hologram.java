package com.nishiyu.enderframelib.api.client;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * A page that floats in the world without a block ({@link Surfaces#hologram}). It is drawn at full brightness.
 *
 * @param sessionId    the session to show
 * @param dimension    the dimension it is in; it is neither drawn nor clicked in the others. {@code null} for the one the player is in
 *                     when it is shown
 * @param center       the center of the page in the world
 * @param widthBlocks  the width in blocks
 * @param heightBlocks the height in blocks
 * @param yawDegrees   the turn around the vertical axis. 0 faces south (+Z). Not used by a billboard
 * @param billboard    whether it always turns to the camera, around the vertical axis only
 * @param maxDistance  it is not drawn farther away than this, in blocks. Infinite unless you set it: a page fades out when it looks too
 *                     small to make out. Players can shorten it in the settings
 * @param interactive  whether players can aim at it and use it. While they aim at it, attack, use and the wheel go to the page and not
 *                     to the world behind it, unless the player sneaks
 */
@ApiStatus.AvailableSince("2.0")
public record Hologram(String sessionId, @Nullable ResourceKey<Level> dimension, Vec3 center, float widthBlocks, float heightBlocks,
                       float yawDegrees, boolean billboard, double maxDistance, boolean interactive) {

    /** In the dimension the player is in when it is shown. Faces south and cannot be clicked. */
    public static Hologram at(String sessionId, Vec3 center, float widthBlocks, float heightBlocks) {
        return new Hologram(sessionId, null, center, widthBlocks, heightBlocks, 0f, false, Double.POSITIVE_INFINITY, false);
    }

    /** Puts it in {@code dimension}, wherever the player is when it is shown. */
    public Hologram in(ResourceKey<Level> dimension) {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, billboard, maxDistance, interactive);
    }

    public Hologram asBillboard() {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, true, maxDistance, interactive);
    }

    public Hologram withYaw(float yawDegrees) {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, false, maxDistance, interactive);
    }

    /** Hides it farther away than {@code maxDistance} blocks, however big it looks from there. */
    public Hologram withMaxDistance(double maxDistance) {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, billboard, maxDistance, interactive);
    }

    /** Lets players aim at it and click, as on a menu. Only where no block is in front of it. */
    public Hologram asInteractive() {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, billboard, maxDistance, true);
    }
}
