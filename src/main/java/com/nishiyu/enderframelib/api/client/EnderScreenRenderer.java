package com.nishiyu.enderframelib.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.ScreenSpace;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the screen of a block entity. {@link Surfaces#block} registers it as it is. Extend it to draw more than the page, such as
 * a moving model, and register your class with NeoForge's {@code EntityRenderersEvent.RegisterRenderers}:
 *
 * <pre>{@code
 * public class MachineRenderer extends EnderScreenRenderer<MachineEntity> {
 *     public MachineRenderer(BlockEntityRendererProvider.Context context) { super(context); }
 *
 *     @Override
 *     public void render(MachineEntity machine, float partialTick, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
 *         super.render(machine, partialTick, pose, buffer, light, overlay);   // the page
 *         renderGears(machine, partialTick, pose, buffer, light, overlay);
 *     }
 * }
 * }</pre>
 *
 * <p>A renderer that already has another base class can keep an instance of this class and call {@link #drawScreen}.</p>
 */
@ApiStatus.AvailableSince("2.0")
public class EnderScreenRenderer<T extends BlockEntity & WebScreenBlockEntity> implements BlockEntityRenderer<T> {
    private final BlockEntityRenderDispatcher dispatcher;

    public EnderScreenRenderer(BlockEntityRendererProvider.Context context) {
        this.dispatcher = context.getBlockEntityRenderDispatcher();
    }

    /** Draws the page. Called for every block of a screen, not only for the master. */
    @Override
    public void render(@NotNull T screen, float partialTick, @NotNull PoseStack poseStack, @NotNull MultiBufferSource buffer, int packedLight, int packedOverlay) {
        drawScreen(screen, poseStack, buffer, packedLight);
    }

    /**
     * Draws only the page. The origin of {@code poseStack} is the corner of the block, as {@link #render} receives it.
     *
     * @return whether something was drawn. It is {@code false} for a block that is not the master, when the camera is behind
     *         the screen, until the page has loaded, and when the screen looks too small to make the page out
     */
    public final boolean drawScreen(T screen, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        return screen.isMaster() && facesCamera(screen)
                && ClientSupport.get().drawScreen(screen, screen.getBlockPos(), poseStack, buffer, packedLight);
    }

    /** Whether the camera is in front of the screen. */
    protected final boolean facesCamera(T screen) {
        return dispatcher.camera == null || isInFront(screen, screen.getBlockPos(), dispatcher.camera.getPosition());
    }

    /** 画面はブロックの facing 側の面（中心から 0.5 先）に貼られている。後ろからは見えないので、ページを組んで描く手間を省く。 */
    static boolean isInFront(WebScreenBlockEntity screen, BlockPos pos, Vec3 camera) {
        Direction facing = facing(screen);
        Vec3 face = Vec3.atCenterOf(pos).add(facing.getStepX() * 0.5, 0, facing.getStepZ() * 0.5);
        return (camera.x - face.x) * facing.getStepX() + (camera.z - face.z) * facing.getStepZ() > 0;
    }

    /** The space the screen covers. Make it larger if you draw outside it; what is outside the view is not rendered. */
    // @Override を付けない: 描く範囲を聞かないローダーでは、受け継ぐメソッドが無い（EF10-3）
    public @NotNull AABB getRenderBoundingBox(@NotNull T screen) {
        return bounds(screen, screen.getBlockPos());
    }

    /** master（左下）から右へ幅、上へ高さ分の箱に、わずかな余白を足す。 */
    static AABB bounds(WebScreenBlockEntity screen, BlockPos pos) {
        return screen.isMaster() ? ScreenSpace.box(screen, pos).inflate(0.05) : new AABB(pos);
    }

    private static Direction facing(WebScreenBlockEntity screen) {
        Direction facing = screen.getFacing();
        return facing == null || facing.getAxis().isVertical() ? Direction.NORTH : facing;
    }

    /**
     * Within Minecraft's usual 64 blocks, and beyond that for as long as the screen looks big enough to make the page out. A renderer
     * that calls {@link #drawScreen} from another base class can ask this method too; otherwise Minecraft stops it at 64 blocks.
     */
    @Override
    public boolean shouldRender(@NotNull T screen, @NotNull Vec3 camera) {
        return BlockEntityRenderer.super.shouldRender(screen, camera) || ClientSupport.get().seesScreen(screen, screen.getBlockPos(), camera);
    }

    /** Always {@code true}: a large screen can be seen while the chunk section of its master is hidden. */
    @Override
    public boolean shouldRenderOffScreen(@NotNull T screen) {
        return true;
    }
}
