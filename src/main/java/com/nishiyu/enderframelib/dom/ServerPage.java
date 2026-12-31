package com.nishiyu.enderframelib.dom;

import com.nishiyu.enderframelib.network.PageContent;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;

/**
 * サーバーの HTML のページを映している文書（EF8-2。論理の側）。ページが替わると本文の全体が届くので、前に届いた本文と比べて、違う所だけを生きている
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

    /** 文書が替わった（前に当てたページは、もう映っていない）。 */
    public void forget() {
        shown = null;
        root = null;
    }

    /** 文書 {@code doc} に {@code page} を映す。同じページをもう映していれば、何もせずに false。 */
    public boolean show(Document doc, PageContent page) {
        if (page.equals(shown)) return false;
        Element fresh = read(page.html());
        putServerCss(fresh, page.css());
        if (root == null) root = new PagePart(doc.getDocumentElement()); // 初めは、今ある文書（作ったときの空のページ）との違いを当てる
        root = root.become(fresh);
        shown = page;
        return true;
    }

    /**
     * 文書 {@code doc} の本文を、{@code from} から {@code to} に書き替えて、違う所だけを当てる（開発のツール。EF13-9）。サーバーのページでなくてもよい。サーバーが
     * 後で同じ本文を送ってきたら、もう映っている。
     */
    public void rewrite(Document doc, String from, String to) {
        if (!keepUp(doc, from, to)) PagePart.rewrite(doc.getDocumentElement(), read(from), read(to));
    }

    /** 映している本文（サーバーのページでなければ空）。 */
    public String html() { return shown == null ? "" : shown.html(); }

    /** 本文が {@code from} のサーバーのページなら、もう {@code to} を映しているものとする（まだの所は、当てる）。 */
    public boolean keepUp(Document doc, String from, String to) { return shown != null && shown.html().equals(from) && show(doc, PageContent.html(to, shown.css(), shown.at())); }

    private static Element read(String html) { return McHostElements.documentParser().parseFromString(html, "text/html").getDocumentElement(); }

    /** {@code <head>} の先頭にサーバーの CSS を置く（ページの CSS が後に来て勝つ）。 */
    private static void putServerCss(Element html, String css) {
        if (css.isEmpty()) return;
        Element style = html.getOwnerDocument().createElement("style");
        style.setAttribute(SERVER_CSS, "");
        style.setTextContent(css);
        html.getOwnerDocument().getHead().prepend(style);
    }
}
