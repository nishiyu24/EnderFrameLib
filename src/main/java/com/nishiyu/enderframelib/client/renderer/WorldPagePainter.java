package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageRequests;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import com.nishiyu.enderframelib.client.media.ScreenSpeakers;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceFit;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceGeometry;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * ブロックの画面と、好きな所に置いた頁を世界に描く（公開の {@code EnderScreenRenderer}・{@code Surfaces.drawPage} の実装。EF8-4 で、Minecraft の
 * 描き手の型から描く処理だけを分けた）。
 */
public final class WorldPagePainter {

    private WorldPagePainter() {}

    /**
     * ブロックの画面を描く。{@code poseStack} はブロックの角が原点（ブロックエンティティの描き手が受け取るまま）。
     *
     * @return 何かを描いたか
     */
    public static boolean drawScreen(WebScreenBlockEntity screen, BlockPos pos, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        ScreenSpeakers.link(pos, screen.getLinkedSpeakers());

        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        double distSqr = Vec3.atCenterOf(pos).distanceToSqr(camera.getPosition());
        String sessionId = screen.getSessionId();
        // 設定の距離より遠い画面の頁は、サーバーに頼まず、見えていない頁と同じく休ませる（EF5-2）
        SessionContext session = isTooFar(distSqr) ? ClientWebManager.getSession(sessionId)
                : SurfaceRenderer.open(sessionId, new PageRequests.Blocks(screen.getScreenWidth(), screen.getScreenHeight()));
        if (session != null) session.screenRunsWhenHidden(screen.runsWhenHidden());
        // レイアウトの画面サイズはセッションを読み込んだときの解像度。ブロックの縦×横は、それを貼る面の大きさ
        SurfaceFit fit = SurfaceGeometry.fit(session, screen.getScreenWidth(), screen.getScreenHeight());
        SurfaceGeometry geometry = fit.content();
        if ((session == null || session.frame() == null || !session.frame().hasScene()) && screen.getLodColor() == 0x00000000) return false;

        SurfaceStyle style = style(screen, pos, packedLight, distSqr);

        Direction facing = screen.getFacing();
        if (facing == null) facing = Direction.NORTH;

        poseStack.pushPose();
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        poseStack.translate(-0.5, -0.5, 0.501);

        // 面の左上（余白の分だけ内側）を原点にして、仮想ピクセルを下向きに数える
        poseStack.translate(fit.offsetX(), screen.getScreenHeight() - fit.offsetY(), 0);
        float scale = geometry.scale();
        poseStack.scale(scale, -scale, scale);

        boolean drawn = SurfaceRenderer.draw(sessionId, geometry, style, poseStack, buffer);

        poseStack.popPose();
        return drawn;
    }

    /**
     * 頁を幅 {@code widthBlocks} の板に描く。左上が原点、x が右、y が上、手前が +z。
     *
     * @return 何かを描いたか
     */
    public static boolean drawPage(String sessionId, float widthBlocks, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        SessionContext session = SurfaceRenderer.open(sessionId, new PageRequests.Blocks(widthBlocks, Float.POSITIVE_INFINITY)); // 高さは頁が決める
        SessionFrame committed = session != null ? session.frame() : null;
        if (committed == null || !committed.hasScene() || committed.width() <= 0 || !(widthBlocks > 0)) return false;
        float scale = widthBlocks / committed.width();
        poseStack.pushPose();
        poseStack.scale(scale, -scale, scale);
        boolean drawn = SurfaceRenderer.draw(sessionId, SurfaceGeometry.ofVirtual(committed.width(), committed.height(), widthBlocks),
                SurfaceStyle.world(packedLight), poseStack, buffer);
        poseStack.popPose();
        return drawn;
    }

    private static boolean isTooFar(double distSqr) {
        double limit = EnderFrameBuiltInConfig.CURRENT.drawDistance(Double.POSITIVE_INFINITY);
        return distSqr > limit * limit;
    }

    /** 画面 {@code screen} の面の描き方（音の位置・遠くの塗り・描き直しの間隔は、ブロックエンティティが答える）。 */
    static SurfaceStyle style(WebScreenBlockEntity screen, BlockPos pos, int packedLight, double distSqr) {
        return SurfaceStyle.world(packedLight)
                .withAudio(SurfaceStyle.Audio.at(pos))
                .withLod(screen.getLodColor(), distSqr, EnderFrameBuiltInConfig.CURRENT.drawDistance(screen.getLodDistance()))
                .withFrameInterval(screen.getFrameIntervalMs());
    }
}
