package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.client.InGameProfiler;
import com.nishiyu.enderframelib.client.McFontResolver;
import io.github.bulixengine.common.HostedViews;
import io.github.bulixengine.core.diag.StageProfiler;
import io.github.bulixengine.core.paint.model.HostContent;
import io.github.bulixengine.core.paint.resource.HostTextures;
import io.github.bulixengine.core.paint.resource.ImageProvider;
import io.github.bulixengine.core.text.model.FontResolver;
import org.lwjgl.opengl.GL32;

import java.util.List;

/**
 * セッションのビューの描画の側のフック（PUBLIC_API_DESIGN の M6f-7C。{@code HostedViews.Hooks} の描画の分。7D で公開の口へ移す）:
 * 画像・動画・キャンバスの画素（{@link MinecraftMediaBridge}）と、Minecraft だけが描ける中身（{@link MinecraftHostTextures}）を渡す。
 * どちらも描画スレッドで動く。面ごとの文脈（音声・ワールドの照明）は {@link MinecraftHostSurface} が描く前に渡す。
 */
public final class SessionPaint {
    private SessionPaint() {}

    /** 画像の読み方（ビューを作るときに 1 度読む）。 */
    public static ImageProvider images() {
        return MinecraftMediaBridge.INSTANCE;
    }

    /** ホストが描く中身（ビューの GPU の描画器を作るたびに読む）。 */
    public static HostTextures hostTextures() {
        return MinecraftHostTextures.INSTANCE;
    }

    /** セッション {@code sessionId} の描画の前に、ホストが描く中身 {@code contents} を細かさ {@code dpr} で用意する（GL の同期を返す）。 */
    public static long beforePaint(List<HostContent> contents, String sessionId, float dpr) {
        return MinecraftHostTextures.INSTANCE.prepare(contents, sessionId, dpr);
    }

    /** {@link #beforePaint} の同期を消す。 */
    public static void afterPaint(long fence) {
        GL32.glDeleteSync(fence);
    }

    /**
     * Minecraft のビューの描画の側のフック（書体・画像・ホストが描く中身・計測器）。セッションの論理の側のフックはこれを継いで足す。
     * {@code sessionId} は {@code <mc-scene>} の場面を引く鍵。
     */
    public static class Hooks implements HostedViews.Hooks {
        private final String sessionId;

        public Hooks(String sessionId) {
            this.sessionId = sessionId;
        }

        @Override public FontResolver fonts() { return McFontResolver.INSTANCE; }

        @Override public ImageProvider images() { return SessionPaint.images(); }

        @Override public HostTextures hostTextures() { return SessionPaint.hostTextures(); }

        @Override public long beforePaint(List<HostContent> contents, float dpr) { return SessionPaint.beforePaint(contents, sessionId, dpr); }

        @Override public void afterPaint(long fence) { SessionPaint.afterPaint(fence); }

        @Override public StageProfiler profiler() { return InGameProfiler.PROFILER; }
    }
}
