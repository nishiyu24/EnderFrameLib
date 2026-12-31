package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.dom.HudTemplate;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;

import java.util.Map;

/**
 * HUD の論理の側（M3f-9b。計画書 §1.18 決定 CE。以前は描画のパッケージの {@code WebHudRenderer} が Minecraft の描画スレッドで
 * DOM を書いていた）。追跡表示の板は {@link TrackerBoards}。Minecraft のスレッドは照準の先のデータ・テンプレート変数の値を集めて渡すだけで、DOM を書くのと
 * 組むのはセッションの論理のスレッド（{@link SessionContext#post}）。
 */
public final class HudLogic {
    private HudLogic() {}

    /** 雛形へコピーする口（翻訳はゲームの言語、{@code data-list} の JSON は {@link JsonLists}）。 */
    static final HudTemplate TEMPLATE = new HudTemplate(ClientLocalEnvProvider::translateKey, JsonLists::parse);

    /**
     * 照準の先のデータをテンプレートへコピーする（論理のスレッド）。
     *
     * @param data 照準の先のデータ（空なら HUD の器を隠す）
     * @param env  テンプレート変数の値（Minecraft のスレッドでコピーしたもの）
     */
    public static void frameStart(SessionContext session, Map<String, String> data, Map<String, String> env) {
        var view = session.view();
        HudTemplateConfig config = session.hud().config();
        Element container = config != null && config.templateRoot != null ? config.container : null;
        if (container == null || !container.isConnected()) {
            session.hud().lastData(null); // コピーできなかった: 文書が届いたら同じデータでもコピーし直す
            return;
        }
        if (data.isEmpty()) {
            container.getStyle().setProperty("display", "none");
        } else {
            container.getStyle().setProperty("display", config.origDisplay);
            Element cloned = (Element) config.templateRoot.cloneNode(true); // 子ごと（引数なしの cloneNode は DOM の決まりどおり浅い）
            TEMPLATE.apply(cloned, data, env);
            // 公開の DOM の口で差し替える（変異として記録され、ビューが組み直す）
            java.util.List<Node> children = new java.util.ArrayList<>();
            for (Node c = cloned.getFirstChild(); c != null; c = c.getNextSibling()) children.add(c);
            container.replaceChildren(children.toArray(new Node[0]));
        }
        view.requestFrame();
    }
}
