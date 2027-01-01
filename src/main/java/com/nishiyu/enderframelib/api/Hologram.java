package com.nishiyu.enderframelib.api;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * A page that floats in the world without a block ({@code Surfaces.hologram}). It is drawn at full brightness.
 *
 * @param sessionId    the session to show
 * @param dimension    the dimension it is in; it is neither drawn nor clicked in the others. {@code null} for the one the player is in
 *                     when it is shown, or for every dimension when it follows an entity
 * @param center       the center of the page in the world. When it follows an entity: from the feet of the entity
 * @param widthBlocks  the width in blocks
 * @param heightBlocks the height in blocks
 * @param yawDegrees   the turn around the vertical axis, as the yaw of an entity: 0 faces south (+Z), 90 west. Not used by a billboard
 * @param pitchDegrees how far it faces up or down, as the pitch of an entity: 90 faces straight down, -90 straight up
 * @param rollDegrees  the turn around its own middle, clockwise for who looks at it
 * @param billboard    whether it always turns to the camera, around the vertical axis only
 * @param follows      the entity it stays with, or {@code null}. It is neither drawn nor clicked while the entity is not there
 * @param maxDistance  it is not drawn farther away than this, in blocks. Infinite unless you set it: a page fades out when it looks too
 *                     small to make out. Players can shorten it in the settings
 * @param interactive  whether players can aim at it and use it. While they aim at it, attack, use and the wheel go to the page and not
 *                     to the world behind it, unless the player sneaks
 */
@ApiStatus.AvailableSince("2.0")
public record Hologram(String sessionId, @Nullable ResourceKey<Level> dimension, Vec3 center, float widthBlocks, float heightBlocks,
                       float yawDegrees, float pitchDegrees, float rollDegrees, boolean billboard, @Nullable UUID follows,
                       double maxDistance, boolean interactive) {

    /** In the dimension the player is in when it is shown. Upright, faces south and cannot be clicked. */
    public static Hologram at(String sessionId, Vec3 center, float widthBlocks, float heightBlocks) {
        return new Hologram(sessionId, null, center, widthBlocks, heightBlocks, 0f, 0f, 0f, false, null, Double.POSITIVE_INFINITY, false);
    }

    /** Puts it in {@code dimension}, wherever the player is when it is shown. */
    public Hologram in(ResourceKey<Level> dimension) {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, pitchDegrees, rollDegrees, billboard, follows, maxDistance, interactive);
    }

    /** Moves it: to a place in the world, or to this distance from the entity it follows. */
    public Hologram centeredAt(Vec3 center) {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, pitchDegrees, rollDegrees, billboard, follows, maxDistance, interactive);
    }

    public Hologram asBillboard() {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, pitchDegrees, rollDegrees, true, follows, maxDistance, interactive);
    }

    public Hologram withYaw(float yawDegrees) {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, pitchDegrees, rollDegrees, false, follows, maxDistance, interactive);
    }

    /**
     * Tilts it. {@code withTilt(-60, 0)} is a desk that faces up, {@code withTilt(90, 0)} hangs under a ceiling. A billboard keeps
     * the tilt while it turns to the camera.
     */
    public Hologram withTilt(float pitchDegrees, float rollDegrees) {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, pitchDegrees, rollDegrees, billboard, follows, maxDistance, interactive);
    }

    /**
     * Keeps it with {@code entity}, as smoothly as the entity moves. The center is then counted from the feet of the entity:
     * {@code Hologram.at(id, new Vec3(0, 2.6, 0), 2f, 0.5f).following(entity).asBillboard()} floats above a player. It does not turn
     * with the entity.
     */
    public Hologram following(Entity entity) {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, pitchDegrees, rollDegrees, billboard, entity.getUUID(), maxDistance, interactive);
    }

    /** Hides it farther away than {@code maxDistance} blocks, however big it looks from there. */
    public Hologram withMaxDistance(double maxDistance) {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, pitchDegrees, rollDegrees, billboard, follows, maxDistance, interactive);
    }

    /** Lets players aim at it and click, as on a menu. Only where no block is in front of it. */
    public Hologram asInteractive() {
        return new Hologram(sessionId, dimension, center, widthBlocks, heightBlocks, yawDegrees, pitchDegrees, rollDegrees, billboard, follows, maxDistance, true);
    }
}
