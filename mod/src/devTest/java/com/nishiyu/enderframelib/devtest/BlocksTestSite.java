package com.nishiyu.enderframelib.devtest;

import com.nishiyu.enderframelib.client.SessionExtensions;
import io.github.bulixengine.demo.blocks.BlocksApp;
import io.github.bulixengine.extension.ElementBehavior;
import io.github.bulixengine.extension.Extension;
import io.github.bulixengine.web.Element;

/**
 * 試験用サイト {@code enderframelib:blocks_test}（ブロックを並べるドラッグ＆ドロップの見本。{@code mod/docs/TEST_SPEC_DRAG_DROP.md}）の
 * 振る舞い。頁の {@code <body data-block-editor>} がクライアントのセッションの文書につながったら、エンジンの見本と同じ
 * {@link BlocksApp#wire} で部品をつなぐ。制御棒でどこに出しても（ディスプレイの面・フローティング画面・自分の画面）同じに動く。
 *
 * <p>処理はクライアントのセッションの中だけで動く（サーバーの文書は変えない）。同じ面を見る他のプレイヤーとは並べたブロックを
 * 分け合わない。開発の起動だけにあり（{@code mod/build.gradle} の {@code devTest}）、配布物には入らない。</p>
 */
public final class BlocksTestSite implements SessionExtensions {

    /** 頁の印の属性。 */
    public static final String ATTRIBUTE = "data-block-editor";

    @Override
    public Extension extension(String sessionId) {
        return ctx -> ctx.behaviors().register(ATTRIBUTE, Wiring::new);
    }

    /** 印の要素 1 つ（文書 1 つ）につき 1 度だけ見本をつなぐ。 */
    private static final class Wiring implements ElementBehavior {
        private final Element element;
        private boolean wired;

        Wiring(Element element) {
            this.element = element;
        }

        @Override
        public void connected() {
            if (wired) return; // 外して付け直した（サーバーの木の取り込み）: つないだものを保つ
            wired = true;
            BlocksApp.wire(element.getOwnerDocument().getDefaultView());
        }
    }
}
