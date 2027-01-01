package com.nishiyu.enderframelib.client.renderer;

import java.util.Objects;

/**
 * 描けなかった面を、いつまた試すか（EF1-10）。毎フレーム試すと、描画器を作って失敗して捨てるのを 1 秒に何十回もくり返し、ゲームごと
 * 重くなった。0.5 秒・1 秒・2 秒…と最大 30 秒まで間を空け、描くもの（ビュー・文書）が替わったらすぐ試す。ページを描く準備の失敗も、同じに扱う
 * （{@link com.nishiyu.enderframelib.client.ClientViews#create}。EF1-19）。描画スレッドだけが触る。
 */
public final class SurfaceRetry {

    static final double FIRST_DELAY_MS = 500, MAX_DELAY_MS = 30_000;

    private Object subject;
    private double delay, retryAt;
    private String lastReason;

    /** {@code subject}（描くものの識別。替われば別のもの）を今試してよいか。 */
    public boolean due(Object subject, double nowMs) {
        return !Objects.equals(this.subject, subject) || nowMs >= retryAt;
    }

    /**
     * 描けなかった。次に試す時刻を決める。
     *
     * @return 記録するか（描くものが替わった後の初めての失敗か、前と違う理由）
     */
    public boolean failed(Object subject, double nowMs, Throwable cause) {
        boolean first = !Objects.equals(this.subject, subject);
        delay = first ? FIRST_DELAY_MS : Math.min(MAX_DELAY_MS, delay * 2);
        retryAt = nowMs + delay;
        this.subject = subject;
        String reason = String.valueOf(cause);
        boolean report = first || !reason.equals(lastReason);
        lastReason = reason;
        return report;
    }
}
