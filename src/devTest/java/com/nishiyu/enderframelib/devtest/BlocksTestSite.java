package com.nishiyu.enderframelib.devtest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import io.github.bulixengine.extension.ElementBehavior;
import io.github.bulixengine.extension.Extension;
import io.github.bulixengine.web.Element;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * 試験用サイト {@code enderframelib:blocks_test}（ブロックを並べるドラッグ＆ドロップのサンプル。{@code docs/TEST_SPEC_DRAG_DROP.html}）の
 * 振る舞い。ページの {@code <body data-block-editor>} がクライアントのセッションの文書につながったら、MOD の {@code devTest} 内に持つ
 * {@link BlocksApp#wire} で部品をつなぐ。制御棒でどこに出しても（ディスプレイの面・フローティング画面・自分の画面）同じに動く。
 *
 * <p>処理はクライアントのセッションの中だけで動く（サーバーの文書は変えない）。同じ面を見る他のプレイヤーとは並べたブロックを
 * 分け合わない。開発の起動だけにあり（{@code build.gradle} の {@code devTest}）、配布物にもエンジンのサンプルにも依存しない（M6f-7T）。</p>
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
public final class BlocksTestSite {

    /** ページの印の属性。 */
    public static final String ATTRIBUTE = "data-block-editor";

    private BlocksTestSite() {}

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        EnderFrameClientAPI.get().addPageExtension(BlocksTestSite::extension);
    }

    static Extension extension(String sessionId) {
        return ctx -> ctx.behaviors().register(ATTRIBUTE, Wiring::new);
    }

    /** 印の要素 1 つ（文書 1 つ）につき 1 度だけサンプルをつなぐ。 */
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
