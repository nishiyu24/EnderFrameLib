package com.nishiyu.enderframelib.dom;

import com.nishiyu.enderframelib.network.PageContent;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;

/**
 * サーバーの HTML の頁を映している文書（EF8-2。論理の側）。頁が替わると本文の全体が届くので、前に届いた本文と比べて、違う所だけを生きている
 * 文書へ当てる。替わっていない要素は、打った値・スクロール・フォーカス・補間・キャンバスの画素をそのまま持ち続ける。
 *
 * <p>比べる相手は、生きている文書ではなく、前に届いた<b>本文</b>（{@link PagePart}）: 生きている方は、値の束縛・一覧の行・打った文字で本文と違って
 * いて、比べると値を本文の字句で消してしまう。</p>
 */
public final class ServerPage {

    /** サーバーが読んだ {@code <link>} の CSS を入れる {@code <style>} の印の属性。 */
    public static final String SERVER_CSS = "data-server-css";

    /** 前に届いた本文（まだ無い・文書が替わったら null）。 */
    private @Nullable PageContent shown;
    private @Nullable PagePart root;

    /** 文書が替わった（前に当てた頁は、もう映っていない）。 */
    public void forget() {
        shown = null;
        root = null;
    }

    /** 文書 {@code doc} に {@code page} を映す。同じ頁をもう映していれば、何もせずに false。 */
    public boolean show(Document doc, PageContent page) {
        if (page.equals(shown)) return false;
        Element fresh = McHostElements.documentParser().parseFromString(page.html(), "text/html").getDocumentElement();
        putServerCss(fresh, page.css());
        if (root == null) root = new PagePart(doc.getDocumentElement()); // 初めは、今ある文書（作ったときの空の頁）との違いを当てる
        root = root.become(fresh);
        shown = page;
        return true;
    }

    /** {@code <head>} の先頭にサーバーの CSS を置く（頁の CSS が後に来て勝つ）。 */
    private static void putServerCss(Element html, String css) {
        if (css.isEmpty()) return;
        Element style = html.getOwnerDocument().createElement("style");
        style.setAttribute(SERVER_CSS, "");
        style.setTextContent(css);
        html.getOwnerDocument().getHead().prepend(style);
    }
}
