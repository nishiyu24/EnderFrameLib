package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.PagePicture;
import java.util.Map;

/** ページの時刻の進め方。裏のスレッドから呼ぶ（{@link OnGame}）。 */
public sealed interface PageClock {
    /** 1 フレーム進める。 */
    void frame();

    /**
     * ビューが次にフレームを要るまでのミリ秒（動きが無ければ無限大）。回る 3D のことは、ビューは知らない（{@link SessionContext#moves}）。確定した
     * フレームを描いてから聞くので、まだ描いていないだけのページを、動いていると見ない。
     */
    double untilNext();

    /** ページの外から届く物（画像）を受け取らせる。自分で進めるページでは、時刻は動かない: 待った長さが、ページの姿に出ない。 */
    void receive();

    /** {@code ms} ミリ秒、時間を進める。 */
    void pass(double ms);

    /** ページの今の時刻（ミリ秒）。 */
    double now();

    /** 画面に出していないページ: 決まった歩みで自分で進めるので、同じ操作なら、いつ動かしても同じ姿になる。 */
    final class Steered implements PageClock {
        private static final double FRAME = 1000 / 60.0;

        private final SessionContext session;
        private final Map<String, String> env;
        private double now;

        /** @param env テンプレート変数の値（{@code @lang} など。動かすたびに変わらない値を渡す） */
        public Steered(SessionContext session, Map<String, String> env) {
            if (!session.steered()) throw new IllegalArgumentException("the game moves the clock of this page: " + session.sessionId());
            this.session = session;
            this.env = env;
        }

        @Override
        public void frame() {
            now += FRAME;
            receive();
        }

        @Override public void receive() { OnGame.await(OnGame.call(() -> session.stepTo(now, env))); }

        @Override public double untilNext() { return OnGame.call(() -> PagePicture.whileDrawn(session, now, session.view()::untilNextFrameMs)); }

        @Override public void pass(double ms) { for (double end = now + ms - FRAME / 2; now < end; ) frame(); }

        @Override public double now() { return now; }
    }

    /** 画面かワールドに出ているページ: ゲームが進めるのを待つ。 */
    final class Live implements PageClock {
        private static final long MOST_MS = 2000;

        private final SessionContext session;

        public Live(SessionContext session) { this.session = session; }

        /** 今までに頼んだことが済んだフレームを待つ。用の無いページはゲームが休ませるので、起こす。 */
        @Override
        public void frame() {
            long before = OnGame.await(session.ask(session::finished));
            session.post(() -> {});
            for (long end = System.currentTimeMillis() + MOST_MS; session.finished() <= before && System.currentTimeMillis() < end; ) sleep(5);
        }

        @Override public double untilNext() { return OnGame.call(() -> session.frame().committed() == null ? 0 : PagePicture.whileDrawn(session, session.nowMs(), session.view()::untilNextFrameMs)); }

        @Override public void receive() { frame(); }

        @Override public void pass(double ms) { sleep((long) ms); }

        @Override public double now() { return session.nowMs(); }

        private static void sleep(long ms) {
            try {
                Thread.sleep(ms);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted");
            }
        }
    }
}
