package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.loader.client.GameSections;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.PageRequests;
import com.nishiyu.enderframelib.client.ClientFrameClock;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceFit;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceGeometry;
import com.nishiyu.enderframelib.client.HostStageTimes;
import com.nishiyu.enderframelib.client.SessionFrame;
import net.minecraft.client.renderer.MultiBufferSource;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * セッションを面に描く唯一の入口。画面・コンテナ画面・HUD・ビルボード・ブロック・ホログラム・アイテム・地図の
 * どのホストも、姿勢（{@code PoseStack}）を作ってここを呼ぶだけで、同期の確認・空の判定・ホバーの取得・
 * 描画の指定の組み立ては 1 か所にある。描くのはセッションのビュー（公開の {@code View}。M6f-7C）が確定したフレーム。置き場所の違いは姿勢と大きさ、描き方の違いは {@link SurfaceStyle}。
 * 描くのは {@link MinecraftHostSurface} だけ。
 */
public final class SurfaceRenderer {

    private SurfaceRenderer() {}

    /**
     * ワールドの面・アイテム・頭の HUD のセッションを返す。面には「開く」指示が無いので、ページがまだ無ければ描く側がサーバーへ頼み、届くまでは
     * {@code null}（ID が無いときも）。大きさを決めるために先に呼ぶ。
     */
    public static @Nullable SessionContext open(String sessionId) { return open(sessionId, null); }

    /** {@link #open(String)}。{@code blocks} は、ページを収める面の大きさ（届いたページの細かさを決める）。 */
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
     * セッションのページを {@code surfaceW × surfaceH} ブロックの面に収める。ページの大きさは、論理の側が確定したフレームのもの（描画の側はビューを
     * 読まない。M3f-9b）。まだ無ければ面の既定の解像度。
     */
    public static SurfaceFit fit(@Nullable SessionContext session, float surfaceW, float surfaceH) {
        SessionFrame f = session != null ? session.frame() : null;
        int pageW = f != null ? f.width() : Math.round(surfaceW * SurfaceGeometry.RESOLUTION);
        int pageH = f != null ? f.height() : Math.round(surfaceH * SurfaceGeometry.RESOLUTION);
        return SurfaceGeometry.fit(pageW, pageH, surfaceW, surfaceH);
    }

    /**
     * 面の大きさ（{@link SurfaceGeometry}）に合わせて、セッションのフレームを描く。{@code poseStack} は、
     * 面の左上を原点に仮想ピクセル 1 つが 1 単位になっていること。
     *
     * @return 何かを描いたか
     */
    public static boolean draw(String sessionId, SurfaceGeometry geometry, SurfaceStyle style,
                               PoseStack poseStack, MultiBufferSource buffer) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        SessionFrame committed = session != null ? session.frame() : null;
        if (committed == null || !committed.hasScene()) return false;
        return paint(worldRequest(session, committed, geometry, style, PageCanvas.world(poseStack, buffer)));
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
     * 描く。{@code canvas} は CSS px 1 つが 1 単位（倍率は呼び手が掛ける）。ブロック数の {@link #draw(String, int, int, SurfaceStyle,
     * PoseStack, MultiBufferSource)} は大きさが 32 px の倍数になりページを引き伸ばすので、押下をページの CSS px へ戻す画面には使わない
     * （M6f-7H-7。高さ 200 のページを 224 に伸ばし、下の要素ほど描いた所と押下がずれた）。
     *
     * @return 何かを描いたか
     */
    public static boolean drawView(String sessionId, SurfaceStyle style, PageCanvas canvas) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        PaintRequest request = session != null ? viewRequest(session, style, canvas) : null;
        return request != null && paint(request);
    }

    /** {@link #drawView} と同じで、先に大きさを聞いたフレーム {@code committed} を描く（その間に、次のフレームが確定していることがある）。 */
    public static boolean drawFrame(SessionContext session, SessionFrame committed, SurfaceStyle style, PageCanvas canvas) {
        return paint(request(session, committed, committed.width(), committed.height(), style, canvas));
    }

    /** {@link #drawView} の描く指定（確定したフレームが無ければ null）: 大きさはフレームのビューの CSS px。 */
    static @Nullable PaintRequest viewRequest(SessionContext session, SurfaceStyle style, PageCanvas canvas) {
        SessionFrame committed = session.frame();
        if (committed == null || !committed.hasScene()) return null;
        return request(session, committed, committed.width(), committed.height(), style, canvas);
    }

    /** ワールドの面を描く指定: 大きさは {@code geometry} の仮想ピクセル（姿勢の 1 単位）。 */
    static PaintRequest worldRequest(SessionContext session, SessionFrame committed, SurfaceGeometry geometry, SurfaceStyle style, PageCanvas canvas) {
        return request(session, committed, geometry.virtualW(), geometry.virtualH(), style, canvas);
    }

    /** 描く指定（大きさは姿勢の単位。描くのは論理の側が確定したフレームだけ。M3f-9b）。 */
    static PaintRequest request(SessionContext session, SessionFrame committed, int width, int height, SurfaceStyle style, PageCanvas canvas) {
        SurfaceStyle.Audio audio = style.audio();
        return new PaintRequest(session, committed, style.hideMounted() ? committed.mounted() : List.of(),
                width, height, canvas, style.light(), audio.play(), audio.twoD(), audio.pos(), style.screenSpaceText(), style.opacity(), style.frameMs());
    }

    /** 描く（描く時刻は描画の側の時刻。ビューの補間はこの時刻で進む）。 */
    private static boolean paint(PaintRequest request) {
        long tSurface = request.begin(HostStageTimes.Stage.SURFACE);
        GameSections.push("enderframelib");
        GameSections.push(request.session().sessionId());
        try {
            boolean openGl = HostGraphics.openGl(), drawable = openGl && !ClientViews.cannotDraw(request.session().view());
            if (drawable && MinecraftHostSurface.draw(request)) return true;
            if (!RenderSystem.isOnRenderThread() || request.opacity() < 1f || drawable && !MinecraftHostSurface.isFailing(request)) return false; // 溶けかけの面には、知らせも出さない
            // ワールドの面は全体を塗り、画面・HUD は文字の周りだけを塗る（HUD の失敗でゲームの画面を隠さない）
            Component reason = openGl ? Component.translatable("enderframelib.message.surface_failed")
                    : Component.translatable("enderframelib.message.needs_opengl", Component.translatable("options.videoTitle"), Component.translatable("options.graphicsApi"));
            request.canvas().notice(reason, request.width(), request.height(), request.screenSpaceText());
            return true;
        } finally {
            GameSections.pop();
            GameSections.pop();
            HostStageTimes.GAME.end(HostStageTimes.Stage.SURFACE, tSurface);
        }
    }
}
