package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.dom.ServerPage;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * ページの CSS の書いてある所 1 つ（EF13-1）。
 *
 * @param at     どれか
 * @param file   ファイルの名前（ファイルでなければ null）
 * @param line   本文の初めの行（1 から）
 * @param from   本文の初めの、HTML の中の場所（ファイルなら 0）
 * @param css    本文
 * @param placed 文書の中の順が分かるか（{@code @import} の先と、文書の木に見つからない {@code <style>} は分からない）
 */
record CssSheet(SheetId at, @Nullable String file, int line, int from, String css, boolean placed) {

    /** ページ {@code session} の全て（分かる限り、文書の順。{@code style="…"} は終わりに）。論理の側。 */
    static List<CssSheet> of(SessionContext session) {
        List<PageFiles.Used> used = new ArrayList<>(session.files().used());
        SourcedText page = used.removeFirst().file();
        used.removeIf(each -> session.files().isScript(each.written()));
        List<PageText.Css> pieces = PageText.css(page.text());
        List<CssSheet> found = new ArrayList<>(), late = new ArrayList<>();
        List<Integer> styles = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            if (pieces.get(i).inline()) late.add(new CssSheet(new SheetId(SheetId.Kind.ATTRIBUTE, "", i), page.at(), pieces.get(i).line(), pieces.get(i).from(), pieces.get(i).css(), false));
            else styles.add(i);
        }
        int nth = 0;
        for (Node node : session.dom().querySelectorAll("style, link[rel~=stylesheet][href]")) {
            if (!(node instanceof Element el)) continue;
            if (!el.getLocalName().equals("style")) {
                String href = el.getAttribute("href");
                for (PageFiles.Used each : used) if (each.written().equals(href)) found.add(file(each, true));
                used.removeIf(each -> each.written().equals(href));
                continue;
            }
            int own = nth++;
            boolean sent = el.hasAttribute(ServerPage.SERVER_CSS); // サーバーが送った、<link> の先のコピー
            if (sent && used.stream().anyMatch(each -> !each.file().isEmpty() && el.getTextContent().contains(each.file().text()))) continue;
            if (sent || page.isEmpty()) {
                found.add(new CssSheet(new SheetId(SheetId.Kind.PAGE, "", own), null, 1, 0, el.getTextContent(), true));
            } else {
                Integer same = styles.stream().filter(i -> alike(pieces.get(i).css(), el.getTextContent())).findFirst().orElse(null);
                if (same == null) continue;
                styles.remove(same);
                found.add(style(pieces, same, page, true));
            }
        }
        for (int i : styles) found.add(style(pieces, i, page, false));
        for (PageFiles.Used each : used) found.add(file(each, false));
        found.addAll(late);
        return found;
    }

    private static CssSheet file(PageFiles.Used file, boolean placed) {
        String at = file.file().at();
        return new CssSheet(new SheetId(SheetId.Kind.FILE, file.written(), 0), at != null ? at : file.written(), 1, 0, file.file().text(), placed);
    }

    private static CssSheet style(List<PageText.Css> pieces, int at, SourcedText page, boolean placed) {
        return new CssSheet(new SheetId(SheetId.Kind.STYLE, "", at), page.at(), pieces.get(at).line(), pieces.get(at).from(), pieces.get(at).css(), placed);
    }

    /** 同じ本文か（HTML を読むと、改行は 1 字になる）。 */
    static boolean alike(String written, @Nullable String inPage) { return inPage != null && written.replace("\r\n", "\n").equals(inPage.replace("\r\n", "\n")); }

    /** 本文の {@code at} 行目の場所（{@code ns:ui/shop.css:12}）。 */
    String place(int at) { return (file == null ? "HTML" : file) + ":" + (line + at - 1); }

    List<CssRule> rules() { return at.kind() == SheetId.Kind.ATTRIBUTE ? List.of(CssReader.inside(css)) : CssReader.rules(css); }
}
