package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceFit;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceGeometry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

public class WebBlockRenderer<T extends BlockEntity & WebScreenBlockEntity> implements BlockEntityRenderer<T> {

    public WebBlockRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public @NotNull AABB getRenderBoundingBox(T be) {
        // 画面の正面の面だけが描かれる。master（左下）から右へ幅、上へ高さ分の箱に、わずかな余白を足す
        BlockPos pos = be.getBlockPos();
        if (!be.isMaster()) return new AABB(pos);
        Direction facing = be.getFacing();
        if (facing == null || facing.getAxis().isVertical()) facing = Direction.NORTH;
        Direction right = facing.getCounterClockWise();
        BlockPos far = pos.relative(right, be.getScreenWidth() - 1).above(be.getScreenHeight() - 1);
        return new AABB(pos).minmax(new AABB(far)).inflate(0.05);
    }

    /**
     * 大きな画面は master のチャンク区画が隠れていても見えることがあるので、区画の可視判定に任せず常に候補に入れる。
     * 視錐台の外は NeoForge が {@link #getRenderBoundingBox} で省く。
     */
    @Override
    public boolean shouldRenderOffScreen(@NotNull T be) {
        return true;
    }

    /**
     * 画面の正面より後ろ（ブロックの裏側）にカメラがあるときは描かない。視錐台には入っていても画面は見えないので、
     * ページ全体を組んで描く手間をここで省く。
     */
    @Override
    public boolean shouldRender(@NotNull T be, @NotNull Vec3 cameraPos) {
        if (!BlockEntityRenderer.super.shouldRender(be, cameraPos)) return false;
        if (!be.isMaster()) return false;
        Direction facing = be.getFacing();
        if (facing == null || facing.getAxis().isVertical()) facing = Direction.NORTH;
        // 画面はブロックの facing 側の面（中心から 0.5 先）に貼られている
        Vec3 face = Vec3.atCenterOf(be.getBlockPos()).add(facing.getStepX() * 0.5, 0, facing.getStepZ() * 0.5);
        double side = (cameraPos.x - face.x) * facing.getStepX() + (cameraPos.z - face.z) * facing.getStepZ();
        return side > 0;
    }

    @Override
    public void render(T be, float partialTick, @NotNull PoseStack poseStack, @NotNull MultiBufferSource buffer, int packedLight, int packedOverlay) {
        if (!be.isMaster()) return;

        com.nishiyu.enderframelib.client.media.ScreenSpeakers.link(be.getBlockPos(), be.getLinkedSpeakers());

        String sessionId = be.getSessionId();
        SessionContext session = SurfaceRenderer.open(sessionId);
        // レイアウトの画面サイズはセッションを読み込んだときの解像度。ブロックの縦×横は、それを貼る面の大きさ
        SurfaceFit fit = SurfaceGeometry.fit(session, be.getScreenWidth(), be.getScreenHeight());
        SurfaceGeometry geometry = fit.content();
        int lodColor = be.getLodColor();
        if ((session == null || session.frame() == null || !session.frame().hasScene()) && lodColor == 0x00000000) return;

        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        double distSqr = Vec3.atCenterOf(be.getBlockPos()).distanceToSqr(camera.getPosition());
        SurfaceStyle style = style(be, be.getBlockPos(), packedLight, distSqr);

        Direction facing = be.getFacing();
        if (facing == null) facing = Direction.NORTH;

        poseStack.pushPose();
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        poseStack.translate(-0.5, -0.5, 0.501);

        // 面の左上（余白の分だけ内側）を原点にして、仮想ピクセルを下向きに数える
        poseStack.translate(fit.offsetX(), be.getScreenHeight() - fit.offsetY(), 0);
        float scale = geometry.scale();
        poseStack.scale(scale, -scale, scale);

        SurfaceRenderer.draw(sessionId, geometry, style, poseStack, buffer);

        poseStack.popPose();
    }

    /** 画面 {@code screen} の面の描き方（音の位置・遠くの塗り・描き直しの間隔は、ブロックエンティティが答える）。 */
    static SurfaceStyle style(WebScreenBlockEntity screen, BlockPos pos, int packedLight, double distSqr) {
        return SurfaceStyle.world(packedLight)
                .withAudio(SurfaceStyle.Audio.at(pos))
                .withLod(screen.getLodColor(), distSqr, screen.getLodDistance())
                .withFrameInterval(screen.getFrameIntervalMs());
    }
}
