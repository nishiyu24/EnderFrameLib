package com.nishiyu.enderframelib.client;

/**
 * ページの大きさを変えてから、その大きさで組んだフレームが出来るまで、描かずに待つか（EF8-7）。前の大きさのフレームを新しい窓に描くと、要素が違う
 * 場所に出る。ページを出す所（画面・HUD）が 1 つずつ持つ。Minecraft のスレッドで使う。
 */
public final class SizeWait {
    /** ほかの出し方が同じセッションを別の大きさにしていて、頼んだ大きさにならないときに、待つのをやめるまで（ミリ秒）。 */
    static final double GIVE_UP_MS = 500;

    private double since = Double.NaN;

    /** {@code session} を {@code width × height}（CSS px）で出す所が、このフレームは描かずに待つか。 */
    public boolean waits(SessionContext session, int width, int height) {
        SessionFrame frame = session.frame();
        return waits(frame.width() == width && frame.height() == height, session.width() == width && session.height() == height, ClientFrameClock.now());
    }

    /**
     * @param fits   確定したフレームが、その大きさで組んだものか
     * @param coming その大きさを頼んであるか（組み終われば出るので、いつまでも待つ）
     */
    boolean waits(boolean fits, boolean coming, double now) {
        if (fits || coming) {
            since = Double.NaN;
            return !fits;
        }
        if (Double.isNaN(since)) since = now;
        return now - since < GIVE_UP_MS;
    }
}
