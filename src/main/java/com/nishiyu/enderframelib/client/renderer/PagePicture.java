package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.host.ViewOutput;

/**
 * 頁 1 枚の写し（DevTools が、撮って比べるのに使う。EF13-4）。画面に出しているかに関係なく、確定したフレームを、専用の描画先に描く。
 *
 * @param pixels 画素（前乗算の ARGB。行は上から）
 */
public record PagePicture(int width, int height, int[] pixels) {
    /**
     * {@code session} の確定したフレームを、時刻 {@code now} の姿で、1 CSS px を {@code density} 画素にして撮る（描画のスレッド。手元の画像が揃うまで
     * 待つので、毎フレームは呼ばない）。まだ組んでいない頁なら {@link IllegalStateException}。
     */
    public static PagePicture take(SessionContext session, double now, float density) {
        FrameSnapshot frame = session.frame().committed();
        if (frame == null) throw new IllegalStateException("the page has no frame yet: " + session.sessionId());
        boolean game = McDrawing.onRenderThread();
        if (game) {
            McDrawing.pass(false, now);
            McDrawing.hostContext();
        }
        try (ViewOutput output = session.view().openOutput(density)) {
            output.render(frame, now);
            return new PagePicture(output.pixelWidth(), output.pixelHeight(), output.pixels().clone());
        } finally {
            if (game) McDrawing.frameDone();
        }
    }
}
