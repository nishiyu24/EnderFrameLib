package com.nishiyu.enderframelib.api.client;

import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** The blocks and the camera of a {@code <mc-scene>} on a page ({@link EnderScreen#getScene}). */
@ApiStatus.AvailableSince("2.0")
@ApiStatus.NonExtendable
public interface BlockScene {

    /** Removes every block, highlight and label. */
    BlockScene clear();

    /** Places a block. {@code null} and air remove the block. */
    BlockScene setBlock(int x, int y, int z, @Nullable BlockState state);

    /** Places the default state of the block with this id. An unknown id is ignored. */
    BlockScene setBlock(int x, int y, int z, String blockId);

    /** Fills the box between two corners. */
    BlockScene fillBlocks(int x1, int y1, int z1, int x2, int y2, int z2, @Nullable BlockState state);

    BlockScene highlightBlock(int x, int y, int z, int argbColor);

    BlockScene clearHighlights();

    /** Shows a text at a block. {@code null} and an empty text remove it. */
    BlockScene setBlockLabel(int x, int y, int z, @Nullable String label);

    /** Hides the blocks above {@code maxY}. */
    BlockScene setMaxVisibleY(int maxY);

    int getMaxVisibleY();

    /** Turns the camera, in degrees. */
    BlockScene setRotation(float pitch, float yaw);

    BlockScene addRotation(float deltaPitch, float deltaYaw);

    BlockScene setZoom(float zoom);

    BlockScene addZoom(float deltaZoom);

    /** Moves the camera sideways, in CSS pixels. */
    BlockScene addPan(float dx, float dy);

    BlockScene resetCamera();

    /** Lets the scene turn on its own. */
    BlockScene setAutoRotate(boolean enable);
}
