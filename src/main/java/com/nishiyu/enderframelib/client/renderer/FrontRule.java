package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.api.HudOptions;
import org.jetbrains.annotations.Nullable;

/**
 * HUD のページを、今、開いている画面の手前に出すか（EF14-3）。サーバーのページがプレイヤーの画面を塞ぎ続けないように、1 つの画面の手前にいられる時間を切り、
 * ゲームのメニューと、そこから開いた画面の手前には出さない（切断と設定は、いつでもできる）。描画のスレッドだけで使う。
 */
final class FrontRule {
    static final long SERVER_LIMIT_MS = HudOptions.SERVER_SECONDS_IN_FRONT * 1000L;

    private @Nullable Object screen;
    private long since, now;
    private boolean menu;

    /**
     * 1 フレームの初め。
     *
     * @param screen   開いている画面（無ければ null）
     * @param gameMenu それが、ゲームのメニューか
     */
    void frame(@Nullable Object screen, boolean gameMenu, long now) {
        this.now = now;
        menu = screen != null && (gameMenu || menu); // メニューから開いた画面は、全部閉じるまでメニューの続き
        if (screen == this.screen) return;
        this.screen = screen;
        since = now;
    }

    boolean inFront(HudOptions options, boolean ofServer) {
        return screen != null && options.inFront() && (!ofServer || !menu && now - since < SERVER_LIMIT_MS);
    }
}
