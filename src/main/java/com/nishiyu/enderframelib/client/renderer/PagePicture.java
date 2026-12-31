package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.WorkPart;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.host.ViewOutput;
import java.util.function.DoubleSupplier;
import java.util.function.Function;

/**
 * ページ 1 枚のコピー（DevTools が、撮って比べるのに使う。EF13-4）。画面に出しているかに関係なく、確定したフレームを、専用の描画先に描く。
 *
 * @param pixels 画素（前乗算の ARGB。行は上から）
 */
public record PagePicture(int width, int height, int[] pixels) {
    /**
     * {@code session} の確定したフレームを、時刻 {@code now} の姿で、1 CSS px を {@code density} 画素にして撮る（描画のスレッド。手元の画像が揃うまで
     * 待つので、毎フレームは呼ばない）。まだ組んでいないページなら {@link IllegalStateException}。
     *
     * @param still 回り続ける 3D とエンティティを、初めの向きで描くか（いつ撮っても同じ絵になる）
     */
    public static PagePicture take(SessionContext session, double now, float density, boolean still) {
        return with(session, now, density, still, output -> new PagePicture(output.pixelWidth(), output.pixelHeight(), output.pixels().clone()));
    }

    /**
     * どこにも出していないページを小さく描き、捨てる前に {@code ask} に聞いた答え。ビューは、描いていないフレームがある間は、すぐ次のフレームが要ると答え、
     * 描画先を閉じると、描いたことを忘れる。画面の絵を小さく描き替えないよう、止めた絵の側に描く。
     */
    public static double whileDrawn(SessionContext session, double now, DoubleSupplier ask) {
        return with(session, now, 1f / Math.max(1, Math.max(session.width(), session.height())), true, output -> ask.getAsDouble());
    }

    private static <T> T with(SessionContext session, double now, float density, boolean still, Function<ViewOutput, T> read) {
        FrameSnapshot frame = session.frame().committed();
        if (frame == null) throw new IllegalStateException("the page has no frame yet: " + session.sessionId());
        boolean game = McDrawing.onRenderThread();
        if (game) {
            McDrawing.pass(false, now);
            McDrawing.hostContext();
            McDrawing.still(still);
        }
        try (ViewOutput output = session.view().openOutput(density)) {
            long from = session.work().start(WorkPart.DRAW);
            output.render(frame, now);
            session.work().end(WorkPart.DRAW, "", from);
            return read.apply(output);
        } finally {
            if (game) {
                McDrawing.still(false);
                McDrawing.frameDone();
            }
        }
    }
}
