package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.dom.McHostElements;
import com.nishiyu.enderframelib.dom.WrittenNodes;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** 今のページと、その HTML の本文（EF13-9）。生きた要素から、書いてある所を答える。論理の側だけで、その場で使い切る（ページは動く）。 */
final class WrittenPage {
    /** 中身を書けない要素。 */
    private static final Set<String> EMPTY = Set.of("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "source", "track", "wbr");

    final PageFiles.Used file;
    final HtmlText text;
    private final WrittenNodes nodes;

    private WrittenPage(SessionContext session, PageFiles.Used file, HtmlText text) {
        this.file = file;
        this.text = text;
        nodes = new WrittenNodes(session.dom().getDocumentElement(), text.document.getDocumentElement());
    }

    /** ページの HTML を読み、同じ本文の間は使い回す。論理の側だけ。 */
    static final class Reader {
        private final SessionContext session;
        private PageFiles.@Nullable Used file;
        private @Nullable HtmlText text;
        private int version = -1;

        Reader(SessionContext session) { this.session = session; }

        /** @param again ファイルを必ず読み直す（書き替える前。見せるだけなら、ページが読み直すまで前の本文でよい） */
        WrittenPage page(boolean again) {
            if (file == null || again || session.files().version() != version) {
                version = session.files().version();
                file = session.files().page();
                String html = text(session);
                if (text == null || !text.text.equals(html)) text = new HtmlText(html, McHostElements.documentParser());
            }
            return new WrittenPage(session, file, text);
        }
    }

    /** ページの HTML の、今の本文（ファイルがここに無いサーバーのページなら、送られてきた本文）。 */
    static String text(SessionContext session) {
        String html = session.files().page().file().text();
        return html.isEmpty() ? session.sync().html() : html;
    }

    /** 要素 {@code live} の書いてある所（本文に無いか、どれか分からなければ null）。 */
    @Nullable HtmlText.Place place(Element live) {
        Node written = nodes.written(live);
        return written == null ? null : text.of(written);
    }

    /** 本文の {@code from} から始まる要素を映しているもの（無ければ null）。 */
    @Nullable Element live(int from) {
        Node written = text.startsAt(from);
        return written != null && nodes.live(written) instanceof Element el ? el : null;
    }

    @Nullable WrittenElement of(Element live) {
        HtmlText.Place at = place(live);
        if (at == null || !(nodes.written(live) instanceof Element written)) return null;
        Map<String, String> attributes = new LinkedHashMap<>();
        for (HtmlText.Attribute each : at.open().attributes()) attributes.put(each.name(), written.hasAttribute(each.name()) ? written.getAttribute(each.name()) : "");
        boolean plain = !EMPTY.contains(at.open().name()) && at.inner() < at.to() && text.tags(at).size() == 1 && !text.text.substring(at.open().to(), at.inner()).contains("<!--");
        return new WrittenElement((file.file().at() == null ? "HTML" : file.file().at()) + ":" + PageText.lineAt(text.text, at.from()), at.from(), at.open().to(), attributes,
                plain ? written.getTextContent() : null, text.text.substring(at.from(), at.to()), nodes.isRepeated(live));
    }

    /** 中身を書ける要素か。 */
    static boolean holds(HtmlText.Place at) { return !EMPTY.contains(at.open().name()); }
}
