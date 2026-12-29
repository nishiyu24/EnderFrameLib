package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nishiyu.enderframelib.api.ScreenSpace;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.PageRequests;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import com.nishiyu.enderframelib.client.media.ScreenSpeakers;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceDetail;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceFit;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceGeometry;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * ブロックの画面と、好きな所に置いた頁を世界に描く（公開の {@code EnderScreenRenderer}・{@code Surfaces.drawPage} の実装。EF8-4 で、Minecraft の
 * 描き手の型から描く処理だけを分けた）。
 */
public final class WorldPagePainter {

    /** 頁をブロックの面から離す、深度の刻みの数（Minecraft が看板の字を板から離すのと同じ）。 */
    private static final int DEPTH_STEPS = 10;

    private WorldPagePainter() {}

    /**
     * ブロックの画面を描く。{@code poseStack} はブロックの角が原点（ブロックエンティティの描き手が受け取るまま）。
     *
     * @return 何かを描いたか
     */
    public static boolean drawScreen(WebScreenBlockEntity screen, BlockPos pos, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        ScreenSpeakers.link(pos, screen.getLinkedSpeakers());

        // 小さく映って見分けられない画面と、設定の距離より遠い画面の頁は、サーバーに頼まず、見えていない頁と同じく休ませる（EF5-5・EF5-2）
        double distSqr = ScreenSpace.distanceSqr(screen, pos, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        float presence = presence(longerSide(screen), distSqr, Double.POSITIVE_INFINITY);
        if (presence <= 0) return false;
        String sessionId = screen.getSessionId();
        SessionContext session = SurfaceRenderer.open(sessionId, new PageRequests.Blocks(screen.getScreenWidth(), screen.getScreenHeight()));
        if (session == null) return false;
        session.screenRunsWhenHidden(screen.runsWhenHidden());
        // レイアウトの画面サイズはセッションを読み込んだときの解像度。ブロックの縦×横は、それを貼る面の大きさ
        SurfaceFit fit = SurfaceGeometry.fit(session, screen.getScreenWidth(), screen.getScreenHeight());
        SurfaceGeometry geometry = fit.content();
        SurfaceStyle style = style(screen, pos, packedLight).withOpacity(presence);

        poseStack.pushPose();
        toFace(poseStack, screen.getFacing(), Math.sqrt(distSqr) + longerSide(screen));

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

    /** ブロックの角の姿勢を、{@code facing} を向いた面の左下（手前が +z）へ移す。{@code distance} は、面の一番遠い所までのおよその距離。 */
    static void toFace(PoseStack poseStack, @org.jetbrains.annotations.Nullable Direction facing, double distance) {
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees(-(facing == null ? Direction.NORTH : facing).toYRot()));
        poseStack.translate(-0.5, -0.5, 0.501);
        // 深度の刻みは距離の 2 乗で粗くなり、遠くでは 0.001 の間が消えて、ブロックの面が頁を隠す（EF5-5）。カメラへ寄せるだけなら、映る所は変わらない
        poseStack.last().pose().scaleLocal((float) (1 - DEPTH_STEPS * distance / (GameRenderer.PROJECTION_Z_NEAR * (1 << 24))));
    }

    private static int longerSide(WebScreenBlockEntity screen) { return Math.max(screen.getScreenWidth(), screen.getScreenHeight()); }

    /** {@code eye} から見て、画面の頁を描くか。 */
    public static boolean isSeen(WebScreenBlockEntity screen, BlockPos pos, Vec3 eye) {
        return presence(longerSide(screen), ScreenSpace.distanceSqr(screen, pos, eye), Double.POSITIVE_INFINITY) > 0;
    }

    /** 長い辺が {@code length} ブロックの面を、{@code distSqr} だけ離れた所から、今の視野でどれだけ濃く描くか（0 なら描かない）。{@code own} は、面が決めた距離。 */
    static float presence(double length, double distSqr, double own) {
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        // 正射影（シェーダーの影）でも、頁を頼むかと濃さは、画面に描くときと同じに決める
        double scale = projection.m33() == 0f ? projection.m11() : SurfaceDetail.scale(Minecraft.getInstance().options.fov().get());
        return presence(length, distSqr, EnderFrameBuiltInConfig.CURRENT.drawDistance(own), scale, ClientViews.faintest());
    }

    static float presence(double length, double distSqr, double limit, double scale, double faintest) {
        return distSqr > limit * limit ? 0f : SurfaceDetail.presence(SurfaceDetail.share(length, scale, Math.sqrt(distSqr)), faintest);
    }

    /** 画面 {@code screen} の面の描き方（音の位置と描き直しの間隔は、ブロックエンティティが答える）。 */
    static SurfaceStyle style(WebScreenBlockEntity screen, BlockPos pos, int packedLight) {
        return SurfaceStyle.world(packedLight)
                .withAudio(SurfaceStyle.Audio.at(pos))
                .withFrameInterval(screen.getFrameIntervalMs());
    }
}
