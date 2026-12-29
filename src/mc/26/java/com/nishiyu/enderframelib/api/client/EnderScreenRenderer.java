package com.nishiyu.enderframelib.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.ScreenSpace;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Draws the page of a block that is a {@link WebScreenBlockEntity}. {@link Surfaces#block} registers it. Extend it to draw more than
 * the page, and register your class with NeoForge's {@code EntityRenderersEvent.RegisterRenderers}.
 */
@ApiStatus.AvailableSince("2.0")
public class EnderScreenRenderer<T extends BlockEntity & WebScreenBlockEntity> implements BlockEntityRenderer<T, EnderScreenRenderer.State<T>> {

    /** What Minecraft keeps between reading the block and drawing it. */
    public static class State<T extends BlockEntity & WebScreenBlockEntity> extends BlockEntityRenderState {
        /** The screen. Pages are read when they are drawn, on the same thread. */
        public @Nullable T screen;
    }

    public EnderScreenRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public State<T> createRenderState() {
        return new State<>();
    }

    @Override
    public void extractRenderState(T screen, State<T> state, float partialTick, Vec3 camera, ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(screen, state, partialTick, camera, breaking);
        state.screen = screen;
    }

    /** Draws the page. Called for every block of a screen, not only for the master. */
    @Override
    public void submit(State<T> state, PoseStack poseStack, SubmitNodeCollector nodes, CameraRenderState camera) {
        if (state.screen != null) drawScreen(state.screen, poseStack, nodes, state.lightCoords);
    }

    /**
     * Draws only the page. The origin of {@code poseStack} is the corner of the block, as {@link #submit} receives it.
     *
     * @return whether something was drawn. It is {@code false} for a block that is not the master, when the camera is behind
     *         the screen, until the page has loaded, and when the screen looks too small to make the page out
     */
    public final boolean drawScreen(T screen, PoseStack poseStack, SubmitNodeCollector nodes, int packedLight) {
        return screen.isMaster() && facesCamera(screen)
                && ClientSupport.get().drawScreen(screen, screen.getBlockPos(), poseStack, nodes, packedLight);
    }

    /** Whether the camera is in front of the screen. */
    protected final boolean facesCamera(T screen) {
        return isInFront(screen, screen.getBlockPos(), Minecraft.getInstance().gameRenderer.getMainCamera().position());
    }

    static boolean isInFront(WebScreenBlockEntity screen, BlockPos pos, Vec3 camera) {
        Direction facing = facing(screen);
        Vec3 face = Vec3.atCenterOf(pos).add(facing.getStepX() * 0.5, 0, facing.getStepZ() * 0.5);
        return (camera.x - face.x) * facing.getStepX() + (camera.z - face.z) * facing.getStepZ() > 0;
    }

    /** The space the screen covers. Make it larger if you draw outside it; what is outside the view is not rendered. */
    @Override
    public AABB getRenderBoundingBox(T screen) {
        return bounds(screen, screen.getBlockPos());
    }

    static AABB bounds(WebScreenBlockEntity screen, BlockPos pos) {
        return screen.isMaster() ? ScreenSpace.box(screen, pos).inflate(0.05) : new AABB(pos);
    }

    private static Direction facing(WebScreenBlockEntity screen) {
        Direction facing = screen.getFacing();
        return facing == null || facing.getAxis().isVertical() ? Direction.NORTH : facing;
    }

    /** Within Minecraft's usual 64 blocks, and beyond that for as long as the screen looks big enough to make the page out. */
    @Override
    public boolean shouldRender(T screen, Vec3 camera) {
        return BlockEntityRenderer.super.shouldRender(screen, camera) || ClientSupport.get().seesScreen(screen, screen.getBlockPos(), camera);
    }

    /** Always {@code true}: a large screen can be seen while the chunk section of its master is hidden. */
    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }
}
