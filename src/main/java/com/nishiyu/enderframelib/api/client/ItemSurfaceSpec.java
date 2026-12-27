package com.nishiyu.enderframelib.api.client;

import org.jetbrains.annotations.ApiStatus;

/**
 * The size and place of a page on an item ({@link Surfaces#item}). Item space is 0..1, after the {@code display}
 * transform of the model.
 *
 * @param virtualWidth           the width of the page in CSS pixels
 * @param virtualHeight          the height of the page in CSS pixels
 * @param widthBlocks            the width in item space. The height follows from the shape of the page
 * @param firstPersonWidthBlocks the largest width in first person, so that the page stays in view
 * @param anchor                 the point the page is placed by
 * @param yRotDegrees            the turn around the vertical axis
 * @param handShift              whether to move the page in first person so that it is easier to read. Leave it out on top
 *                               of a model, whose {@code display} decides the place
 * @param left                   the left edge in item space, for {@link Anchor#ABSOLUTE}
 * @param top                    the top edge in item space (1 is the top), for {@link Anchor#ABSOLUTE}
 * @param zOffset                how far the page is in front of its normal place, in item space
 */
@ApiStatus.AvailableSince("2.0")
public record ItemSurfaceSpec(int virtualWidth, int virtualHeight, float widthBlocks, float firstPersonWidthBlocks,
                              Anchor anchor, float yRotDegrees, boolean handShift,
                              float left, float top, float zOffset) {

    /** Without the shift in first person: the {@code display} of the model decides the place. */
    public ItemSurfaceSpec(int virtualWidth, int virtualHeight, float widthBlocks, float firstPersonWidthBlocks,
                           Anchor anchor, float yRotDegrees) {
        this(virtualWidth, virtualHeight, widthBlocks, firstPersonWidthBlocks, anchor, yRotDegrees, false, 0f, 0f, 0f);
    }

    /** In the center, with the same width in first person. */
    public static ItemSurfaceSpec centered(int virtualWidth, int virtualHeight, float widthBlocks) {
        return new ItemSurfaceSpec(virtualWidth, virtualHeight, widthBlocks, widthBlocks, Anchor.CENTER, 0f);
    }

    /**
     * On a rectangle of the texture, in texture pixels from the top left. The page moves with the item or map. Its width is
     * that of the rectangle; its height follows from the shape of the page.
     *
     * @param virtualWidth  the width of the page in CSS pixels
     * @param virtualHeight the height of the page in CSS pixels
     * @param textureWidth  the width of the texture: 16 for an item, 128 for an open map
     * @param textureHeight the height of the texture
     * @param x             the left edge of the rectangle
     * @param y             the top edge of the rectangle
     * @param width         the width of the rectangle
     */
    public static ItemSurfaceSpec onTexture(int virtualWidth, int virtualHeight, int textureWidth, int textureHeight,
                                            float x, float y, float width) {
        float w = width / textureWidth;
        return new ItemSurfaceSpec(virtualWidth, virtualHeight, w, w, Anchor.ABSOLUTE, 0f, false,
                x / textureWidth, 1f - y / textureHeight, 0f);
    }

    /** Moves the page in first person so that it is easier to read. */
    public ItemSurfaceSpec withHandShift() {
        return new ItemSurfaceSpec(virtualWidth, virtualHeight, widthBlocks, firstPersonWidthBlocks, anchor, yRotDegrees, true,
                left, top, zOffset);
    }

    public ItemSurfaceSpec withZOffset(float zOffset) {
        return new ItemSurfaceSpec(virtualWidth, virtualHeight, widthBlocks, firstPersonWidthBlocks, anchor, yRotDegrees, handShift,
                left, top, zOffset);
    }

    /** The point the page is placed by. */
    public enum Anchor {
        /** The center of the page is the center of item space (0.5, 0.5). */
        CENTER,
        /** The bottom left of the page is the bottom left of item space (0, 0). */
        BOTTOM_LEFT,
        /** The top left of the page is at {@code left}, {@code top}. {@link #onTexture} uses this. */
        ABSOLUTE
    }
}
