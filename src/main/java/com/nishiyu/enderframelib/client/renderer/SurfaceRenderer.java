package com.nishiyu.enderframelib.client.renderer;

import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.gui.Font;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.PageRequests;
import com.nishiyu.enderframelib.client.ClientFrameClock;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceGeometry;
import com.nishiyu.enderframelib.client.InGameProfiler;
import com.nishiyu.enderframelib.client.SessionFrame;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.List;

/**
 * セッションを面に描く唯一の入口。画面・コンテナ画面・HUD・ビルボード・ブロック・ホログラム・アイテム・地図の
 * どのホストも、姿勢（{@code PoseStack}）を作ってここを呼ぶだけで、同期の確認・空の判定・ホバーの取得・
 * 描画の指定の組み立ては 1 か所にある。描くのはセッションのビュー（公開の {@code View}。M6f-7C）が確定したフレーム。置き場所の違いは姿勢と大きさ、描き方の違いは {@link SurfaceStyle}。
 * 描くのは {@link MinecraftHostSurface} だけ。
 */
public final class SurfaceRenderer {

    private static final int FAILURE_BACKGROUND = 0xE0202028;

    private SurfaceRenderer() {}

    /**
     * 世界の面・品物・頭の HUD のセッションを返す。面には「開く」指示が無いので、頁がまだ無ければ描く側がサーバーへ頼み、届くまでは
     * {@code null}（ID が無いときも）。大きさを決めるために先に呼ぶ。
     */
    public static @Nullable SessionContext open(String sessionId) { return open(sessionId, null); }

    /** {@link #open(String)}。{@code blocks} は、頁を収める面の大きさ（届いた頁の細かさを決める）。 */
    static @Nullable SessionContext open(String sessionId, PageRequests.@Nullable Blocks blocks) {
        if (sessionId == null || sessionId.isEmpty()) return null;
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) {
            PageRequests.ask(sessionId, blocks);
            return null;
        }
        session.use().drawn(ClientFrameClock.now());
        session.seen();
        ClientScreenInteractionManager.ensureSynced(sessionId);
        return session;
    }

    /**
     * 面の大きさ（{@link SurfaceGeometry}）に合わせて、セッションのフレームを描く。{@code poseStack} は、
     * 面の左上を原点に仮想ピクセル 1 つが 1 単位になっていること。
     *
     * @return 何かを描いたか
     */
    public static boolean draw(String sessionId, SurfaceGeometry geometry, SurfaceStyle style,
                               PoseStack poseStack, MultiBufferSource buffer) {
        if (style.lodActive()) return drawLod(style.lodColor(), geometry.virtualW(), geometry.virtualH(), poseStack, buffer);
        SessionContext session = ClientWebManager.getSession(sessionId);
        SessionFrame committed = session != null ? session.frame() : null;
        if (committed == null || !committed.hasScene()) return false;
        return paint(worldRequest(session, committed, geometry, style, poseStack, buffer));
    }

    /**
     * 大きさをブロック数で与えて、セッションのフレームを描く（画面・HUD・ビルボードのように、仮想解像度ではなく画面空間で描く面）。
     * 一部を省くときは {@link SurfaceStyle#hideMounted}（ビューの {@code render} の {@code hidden}。レイアウトと当たり判定は変えない）。
     */
    public static boolean draw(String sessionId, int widthBlocks, int heightBlocks,
                               SurfaceStyle style, PoseStack poseStack, MultiBufferSource buffer) {
        return draw(sessionId, SurfaceGeometry.ofBlocks(widthBlocks, heightBlocks), style, poseStack, buffer);
    }

    /**
     * 画面の空間の面（GUI の画面・コンテナ画面・HUD）: セッションが確定したフレームを、そのビューの大きさ（CSS px）のまま姿勢の原点から
     * 描く。{@code poseStack} は CSS px 1 つが 1 単位（倍率は呼び手が掛ける）。ブロック数の {@link #draw(String, int, int, SurfaceStyle,
     * PoseStack, MultiBufferSource)} は大きさが 32 px の倍数になり頁を引き伸ばすので、押下を頁の CSS px へ戻す画面には使わない
     * （M6f-7H-7。高さ 200 の頁を 224 に伸ばし、下の要素ほど描いた所と押下がずれた）。
     *
     * @return 何かを描いたか
     */
    public static boolean drawView(String sessionId, SurfaceStyle style, PoseStack poseStack, MultiBufferSource buffer) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        PaintRequest request = session != null ? viewRequest(session, style, poseStack, buffer) : null;
        if (request == null) return false;
        if (style.lodActive()) return drawLod(style.lodColor(), request.width(), request.height(), poseStack, buffer);
        return paint(request);
    }

    /** {@link #drawView} の描く指定（確定したフレームが無ければ null）: 大きさはフレームのビューの CSS px。 */
    static @Nullable PaintRequest viewRequest(SessionContext session, SurfaceStyle style, PoseStack poseStack, MultiBufferSource buffer) {
        SessionFrame committed = session.frame();
        if (committed == null || !committed.hasScene()) return null;
        return request(session, committed, committed.width(), committed.height(), style, poseStack, buffer);
    }

    /** 世界の面を描く指定: 大きさは {@code geometry} の仮想ピクセル（姿勢の 1 単位）。 */
    static PaintRequest worldRequest(SessionContext session, SessionFrame committed, SurfaceGeometry geometry, SurfaceStyle style, PoseStack poseStack, MultiBufferSource buffer) {
        return request(session, committed, geometry.virtualW(), geometry.virtualH(), style, poseStack, buffer);
    }

    /** 描く指定（大きさは姿勢の単位。描くのは論理の側が確定したフレームだけ。M3f-9b）。 */
    static PaintRequest request(SessionContext session, SessionFrame committed, int width, int height, SurfaceStyle style,
                                PoseStack poseStack, MultiBufferSource buffer) {
        SurfaceStyle.Audio audio = style.audio();
        return new PaintRequest(session, committed, style.hideMounted() ? committed.mounted() : List.of(),
                width, height, poseStack, buffer, style.light(), audio.play(), audio.twoD(), audio.pos(), style.screenSpaceText(), style.frameMs());
    }

    /** 描く（描く時刻は描画の側の時刻。ビューの補間はこの時刻で進む）。 */
    private static boolean paint(PaintRequest request) {
        long tSurface = InGameProfiler.PROFILER.begin(com.nishiyu.enderframelib.client.HostStageTimes.Stage.SURFACE);
        try {
            if (MinecraftHostSurface.draw(request)) return true;
            if (!RenderSystem.isOnRenderThread() || !MinecraftHostSurface.isFailing(request)) return false;
            drawFailure(request);
            return true;
        } finally {
            InGameProfiler.PROFILER.end(com.nishiyu.enderframelib.client.HostStageTimes.Stage.SURFACE, tSurface);
        }
    }

    /**
     * 描けない面の代わりの板: 地の色と「表示できません」（EF1-10）。世界の面は全体を塗り、画面・HUD は文字の周りだけを塗る（HUD の失敗で
     * ゲームの画面を隠さない）。
     */
    private static void drawFailure(PaintRequest request) {
        Font font = Minecraft.getInstance().font;
        Component text = Component.translatable("enderframelib.message.surface_failed");
        float textW = font.width(text), scale = Math.min(2f, request.width() * 0.9f / textW);
        boolean screen = request.screenSpaceText();
        float w = screen ? (textW + 8) * scale : request.width(), h = screen ? (font.lineHeight + 8) * scale : request.height();
        PoseStack pose = request.poseStack();
        drawLod(FAILURE_BACKGROUND, w, h, pose, request.buffer());
        pose.pushPose();
        pose.translate((w - textW * scale) / 2, (h - font.lineHeight * scale) / 2, 0);
        pose.scale(scale, scale, 1f);
        font.drawInBatch(text, 0, 0, 0xFFFFFFFF, false, pose.last().pose(), request.buffer(), Font.DisplayMode.POLYGON_OFFSET, 0,
                LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    /** 遠距離の面: 全体を 1 色で塗る（アルファ 0 なら何も描かない）。 */
    private static boolean drawLod(int argb, float w, float h, PoseStack poseStack, MultiBufferSource buffer) {
        if ((argb >>> 24) == 0) return false;
        Matrix4f m = poseStack.last().pose();
        VertexConsumer b = buffer.getBuffer(RenderType.gui());
        b.addVertex(m, 0, 0, 0).setColor(argb);
        b.addVertex(m, 0, h, 0).setColor(argb);
        b.addVertex(m, w, h, 0).setColor(argb);
        b.addVertex(m, w, 0, 0).setColor(argb);
        return true;
    }
}
