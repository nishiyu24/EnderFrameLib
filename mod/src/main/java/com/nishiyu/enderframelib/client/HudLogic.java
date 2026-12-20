package com.nishiyu.enderframelib.client;

import io.github.bulixengine.common.Document;
import io.github.bulixengine.core.dom.Bindings;
import io.github.bulixengine.core.dom.node.HtmlNode;

import java.util.Map;

/**
 * HUD と追跡表示の論理の側（M3f-9b。計画書 §1.18 決定 CE。以前は描画のパッケージの {@code WebHudRenderer} が Minecraft の描画スレッドで
 * DOM を書き、板を組んでいた）。Minecraft のスレッドは画面の大きさ・照準の先のデータ・テンプレート変数の値を集めて渡すだけで、DOM を書くのと
 * 組むのはセッションの論理のスレッド（{@link SessionContext#post}）。
 */
public final class HudLogic {
    private HudLogic() {}

    /**
     * 1 フレームの HUD の論理の側（論理のスレッド）: ビューポートを画面に合わせ、照準の先のデータが変わっていれば（{@code data} が null で
     * なければ）テンプレートへ写す。
     *
     * @param data 照準の先のデータ（変わっていなければ null。空なら HUD の器を隠す）
     * @param env  テンプレート変数の値（Minecraft のスレッドで写したもの。{@code data} が null なら null）
     */
    public static void frameStart(SessionContext session, int virtualWidth, int virtualHeight, Map<String, String> data, Map<String, String> env) {
        var view = session.view();
        if (session.width() != virtualWidth || session.height() != virtualHeight) session.requestResize(virtualWidth, virtualHeight);
        if (data == null) return;
        HudTemplateConfig config = session.hudConfig();
        HtmlNode root = session.rootNode();
        HtmlNode container = config != null && config.templateRoot != null && root != null ? root.getElementById(config.containerId) : null;
        if (container == null) {
            session.setLastHudData(null); // 写せなかった: 文書が届いたら同じデータでも写し直す
            return;
        }
        if (data.isEmpty()) {
            container.setStyleProperty("display", "none");
        } else {
            container.setStyleProperty("display", config.origDisplay);
            HtmlNode cloned = config.templateRoot.cloneNode(true); // 子ごと（引数なしの cloneNode は DOM の決まりどおり浅い）
            Bindings.applyHudTemplateData(cloned, data, env);
            // 公開の DOM の口で差し替える（変異として記録され、ビューが組み直す。内部の NodeBuild は台帳に載らず前の中身のまま描いた）
            if (container instanceof io.github.bulixengine.web.Element el) el.replaceChildren(cloned.children().toArray(new io.github.bulixengine.web.Node[0]));
        }
        view.requestFrame();
    }

    /**
     * 追跡表示の板 1 枚の HTML（論理のスレッド。テンプレートを写した部分木と、セッションの文書の作者の CSS。{@link TrackerBoard} が読む）。
     * 文書がまだ無ければ null。
     */
    static String trackerHtml(SessionContext session, TrackerEntry entry, Map<String, String> data, Map<String, String> env) {
        Document doc = session.document();
        if (doc == null) return null;
        HtmlNode instance = entry.templateNode.cloneNode(true);
        Bindings.applyHudTemplateData(instance, data, env);
        instance.setAttribute("style", instance.getAttributeOr("style", "") + "; display: flex;");
        String css = doc.authorCss() != null ? doc.authorCss() : "";
        return "<style>" + css.replace("</", "<\\/") + "</style></head><body>" + (instance instanceof io.github.bulixengine.web.Element el ? el.getOuterHTML() : "") + "</body>";
    }
}
