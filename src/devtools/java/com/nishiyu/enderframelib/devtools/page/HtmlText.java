package com.nishiyu.enderframelib.devtools.page;

import io.github.bulixengine.web.DOMParser;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * ページの HTML の本文と、その中の要素の場所（EF13-9）。文書の木には場所が無い。どのタグがどの要素になるか（省いたタグ・閉じ忘れ・表の中の字の
 * 直し方）は、エンジンの解析器だけが知っているので、開始タグに番号を書き足した本文を読ませて、木の方から番号を読む。
 */
final class HtmlText {
    /** 開始タグに書き足す番号（読んだ木からは、すぐ外す）。 */
    private static final String MARK = "data-enderframe-devtools-at";
    /** 中のタグを読まない要素。 */
    private static final Set<String> RAW = Set.of("script", "style", "textarea", "title", "xmp", "iframe", "noembed", "noframes");

    /** 属性 1 つ。値が無ければ {@code valueFrom} は -1。引用符が無ければ {@code quote} は 0。 */
    record Attribute(String name, int from, int to, int valueFrom, int valueTo, char quote) {}

    /** 書いてあるタグ。{@code nameTo} はタグの名前の終わり。 */
    record Tag(String name, int from, int to, int nameTo, boolean closes, List<Attribute> attributes) {}

    /**
     * 要素の書いてある所。
     *
     * @param open  開始タグ
     * @param inner 中身の終わり（終了タグの前。空の要素なら開始タグの終わり）
     * @param to    要素の終わり
     */
    record Place(Tag open, int inner, int to) {
        int from() { return open.from; }
    }

    final String text;
    /** 読んだ文書（番号は外してある）。 */
    final @Nullable Document document;
    private final List<Tag> tags = new ArrayList<>();
    /** 読んだ木の要素 → 開始タグの番号。 */
    private final Map<Node, Integer> marks = new IdentityHashMap<>();
    private final Map<Node, Place> places = new IdentityHashMap<>();

    /** 木を読まない（タグの読み手だけ）。 */
    private HtmlText(String text) {
        this.text = text;
        document = null;
    }

    HtmlText(String text, DOMParser parser) {
        this.text = text;
        read();
        StringBuilder marked = new StringBuilder(text.length() + 48 * tags.size());
        int copied = 0;
        for (int i = 0; i < tags.size(); i++) {
            if (tags.get(i).closes) continue;
            marked.append(text, copied, tags.get(i).nameTo).append(' ').append(MARK).append("=\"").append(i).append('"');
            copied = tags.get(i).nameTo;
        }
        marked.append(text, copied, text.length());
        document = parser.parseFromString(marked.toString(), "text/html");
        Set<Integer> seen = new HashSet<>(), twice = new HashSet<>();
        unmark(document.getDocumentElement(), seen, twice);
        marks.values().removeAll(twice);
        place(document.getDocumentElement(), text.length(), new HashSet<>());
    }

    /** 読んだ木の要素 {@code written} の書いてある所（解析器が足したか、2 つに分けた要素なら null）。 */
    @Nullable Place of(Node written) { return places.get(written); }

    /** 本文の {@code from} から始まる要素（無ければ null）。 */
    @Nullable Node startsAt(int from) {
        for (Map.Entry<Node, Place> each : places.entrySet()) if (each.getValue().from() == from) return each.getKey();
        return null;
    }

    /** 本文の {@code to} で終わる要素のうち、一番外のものの初め（無ければ -1）。 */
    int startOf(int to) { return places.values().stream().filter(each -> each.to == to).mapToInt(Place::from).min().orElse(-1); }

    /** 要素 {@code at} とその中の開始タグ（書いた順）。 */
    List<Tag> tags(Place at) { return tags.stream().filter(each -> !each.closes && each.from >= at.from() && each.to <= at.to).toList(); }

    /** 開始タグ 1 つだけの本文を読む。1 つでなければ null。 */
    static @Nullable Tag tag(String text) {
        Tag tag = new HtmlText(text).tag(0, 1, false);
        return tag != null && tag.to == text.length() ? tag : null;
    }

    /** {@code node} の子（{@code <template>} なら、その中身）。 */
    static List<Node> children(Node node) {
        List<Node> all = new ArrayList<>();
        Node host = node instanceof HTMLTemplateElement t ? t.getContent() : node;
        for (Node child = host.getFirstChild(); child != null; child = child.getNextSibling()) all.add(child);
        return all;
    }

    // ------------------------------------------------------------------ 木から番号を読む

    private void unmark(Node node, Set<Integer> seen, Set<Integer> twice) {
        if (node instanceof Element el && el.hasAttribute(MARK)) {
            int at = Integer.parseInt(el.getAttribute(MARK));
            el.removeAttribute(MARK);
            if (seen.add(at)) marks.put(el, at);
            else twice.add(at);
        }
        for (Node child : children(node)) unmark(child, seen, twice);
    }

    /**
     * {@code node} とその中の場所を決める。
     *
     * @param end   この後の、中でない初めの開始タグ（終わりのタグは、それより前にある）
     * @param taken もう、ほかの要素の終わりに使ったタグ
     * @return 中身の終わり
     */
    private int place(Node node, int end, Set<Integer> taken) {
        Integer at = marks.get(node);
        List<Node> inside = new ArrayList<>();
        for (Node child : children(node)) if (child instanceof Element) inside.add(child);
        int last = at == null ? 0 : tags.get(at).to;
        for (int i = 0; i < inside.size(); i++) {
            int next = end;
            for (int j = i + 1; j < inside.size() && next == end; j++) next = first(inside.get(j), end);
            last = Math.max(last, place(inside.get(i), next, taken));
        }
        if (at == null) return last;
        Tag open = tags.get(at);
        for (int i = at + 1; i < tags.size() && tags.get(i).from < end; i++) {
            Tag tag = tags.get(i);
            if (!tag.closes || tag.from < last || !tag.name.equals(open.name) || !taken.add(i)) continue;
            places.put(node, new Place(open, tag.from, tag.to));
            return tag.to;
        }
        boolean empty = inside.isEmpty() && node.getFirstChild() == null;
        int to = empty ? open.to : Math.max(last, textEnd(at + 1, last, end));
        places.put(node, new Place(open, to, to));
        return to;
    }

    /** 終了タグを省いた要素の終わり: 次のタグの前（後ろの空白は、中身に数えない）。 */
    private int textEnd(int tag, int from, int end) {
        while (tag < tags.size() && tags.get(tag).from < from) tag++;
        int to = tag < tags.size() ? Math.min(end, tags.get(tag).from) : end;
        while (to > from && Character.isWhitespace(text.charAt(to - 1))) to--;
        return to;
    }

    /** {@code node} の中の、初めに書いてある開始タグの場所。 */
    private int first(Node node, int end) {
        Integer at = marks.get(node);
        if (at != null) return tags.get(at).from;
        int found = end;
        for (Node child : children(node)) found = Math.min(found, first(child, end));
        return found;
    }

    // ------------------------------------------------------------------ タグを読む

    private void read() {
        int at = 0;
        while ((at = text.indexOf('<', at)) >= 0) {
            if (text.startsWith("<!--", at)) {
                int end = text.startsWith("<!-->", at) ? at + 2 : text.startsWith("<!--->", at) ? at + 3 : text.indexOf("-->", at + 4);
                at = end < 0 ? text.length() : end + 3;
                continue;
            }
            boolean closes = text.startsWith("</", at);
            int name = at + (closes ? 2 : 1);
            if (name >= text.length() || !isLetter(text.charAt(name))) {
                boolean bogus = closes || name < text.length() && (text.charAt(name) == '!' || text.charAt(name) == '?');
                int end = bogus ? text.indexOf('>', at) : at;
                if (end < 0) return;
                at = end + 1;
                continue;
            }
            Tag tag = tag(at, name, closes);
            if (tag == null) return;
            tags.add(tag);
            at = tag.to;
            if (!closes && RAW.contains(tag.name)) {
                int end = end(tag.name, at);
                if (end < 0) return;
                at = end;
            }
        }
    }

    private static boolean isLetter(char c) { return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z'; }

    private static boolean isSpace(char c) { return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f'; }

    /** 要素 {@code name} の終了タグの初め。 */
    private int end(String name, int from) {
        for (int at = from; (at = text.indexOf("</", at)) >= 0; at += 2) {
            int to = at + 2 + name.length();
            if (text.regionMatches(true, at + 2, name, 0, name.length()) && (to == text.length() || isSpace(text.charAt(to)) || text.charAt(to) == '>' || text.charAt(to) == '/')) return at;
        }
        return -1;
    }

    /** 閉じていないタグなら null（解析器も捨てる）。 */
    private @Nullable Tag tag(int from, int name, boolean closes) {
        int at = name, most = text.length();
        while (at < most && !isSpace(text.charAt(at)) && text.charAt(at) != '>' && text.charAt(at) != '/') at++;
        int nameTo = at;
        Map<String, Attribute> attributes = new HashMap<>();
        List<Attribute> inOrder = new ArrayList<>();
        while (true) {
            while (at < most && (isSpace(text.charAt(at)) || text.charAt(at) == '/')) at++;
            if (at >= most) return null;
            if (text.charAt(at) == '>') return new Tag(text.substring(name, nameTo).toLowerCase(Locale.ROOT), from, at + 1, nameTo, closes, List.copyOf(inOrder));
            int start = at++;
            while (at < most && !isSpace(text.charAt(at)) && "/>=".indexOf(text.charAt(at)) < 0) at++;
            String called = text.substring(start, at).toLowerCase(Locale.ROOT);
            int nameEnd = at, valueFrom = -1, valueTo = -1;
            char quote = 0;
            while (at < most && isSpace(text.charAt(at))) at++;
            if (at < most && text.charAt(at) == '=') {
                at++;
                while (at < most && isSpace(text.charAt(at))) at++;
                if (at >= most) return null;
                if (text.charAt(at) == '"' || text.charAt(at) == '\'') {
                    quote = text.charAt(at);
                    valueFrom = at + 1;
                    valueTo = text.indexOf(quote, valueFrom);
                    if (valueTo < 0) return null;
                    at = valueTo + 1;
                } else {
                    valueFrom = at;
                    while (at < most && !isSpace(text.charAt(at)) && text.charAt(at) != '>') at++;
                    valueTo = at;
                }
            } else {
                at = nameEnd;
            }
            Attribute one = new Attribute(called, start, valueFrom < 0 ? nameEnd : at, valueFrom, valueTo, quote);
            if (attributes.putIfAbsent(called, one) == null) inOrder.add(one); // 同じ名前の 2 つ目は、解析器も捨てる
        }
    }
}
