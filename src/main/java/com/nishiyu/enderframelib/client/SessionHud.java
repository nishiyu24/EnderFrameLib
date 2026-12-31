package com.nishiyu.enderframelib.client;

import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** HUD か追跡表示にしたページの状態（{@link SessionContext#hud}）。文書を外すと、大きさの待ちのほかは空に戻る。 */
public final class SessionHud {
    /** 論理の側が文書を読んだときに結ぶ。Minecraft のスレッドは、購読と照準のデータを集めるときに読む。 */
    private volatile @Nullable HudTemplateConfig config;
    private volatile @Nullable TrackerEntry tracker;
    /** テンプレートへ最後にコピーした照準のデータ（Minecraft のスレッドが集めて比べる。論理の側は、文書を外したときに捨てる）。 */
    private volatile @Nullable Map<String, String> lastData;
    private int tick;
    private final SizeWait size = new SizeWait();

    public @Nullable HudTemplateConfig config() { return config; }

    void config(HudTemplateConfig next) {
        config = next;
        lastData = null;
    }

    public @Nullable TrackerEntry tracker() { return tracker; }

    void tracker(TrackerEntry next) { tracker = next; }

    public @Nullable Map<String, String> lastData() { return lastData; }

    /** @param data コピーしたデータ（コピーできなかったなら null。文書が届いたら、同じデータでもコピーし直す） */
    public void lastData(@Nullable Map<String, String> data) { lastData = data; }

    /** 値をこの tick にまだ集めていなければ true（1 tick に 1 度だけ集める。まだ 1 度もコピーしていなければ、いつも集める）。 */
    public boolean nextTick(int now) {
        if (lastData != null && tick == now) return false;
        tick = now;
        return true;
    }

    /** HUD としての、大きさの待ち（同じセッションを画面にも出すと、画面は自分の待ちを持つ）。 */
    public SizeWait size() { return size; }

    void clear() {
        config = null;
        tracker = null;
        lastData = null;
    }
}
