package com.nishiyu.enderframelib.devtools.page;

import java.util.List;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** HTML の本文の、要素 1 つの所だけの書き替え（EF13-9）。ほかの字には、書き方も含めて触らない。 */
final class HtmlEdit {
    /**
     * 書き替えた本文。
     *
     * @param at 書き替えの後に選ぶ要素の初め（無ければ -1）
     */
    record Edited(String html, int at) {}

    /** 値の中でそのまま書くと、ほかの字に読まれうる {@code &}。 */
    private static final Pattern MARK = Pattern.compile("&(?=[a-zA-Z#])");

    private HtmlEdit() {}

    /** 打った「{@code 名前="値"}」（いくつでも）を読む。属性として読めなければ null。 */
    static @Nullable List<HtmlText.Attribute> attributes(String typed) {
        HtmlText.Tag tag = HtmlText.tag("<a " + typed + ">");
        return tag == null || tag.attributes().isEmpty() || tag.attributes().stream().anyMatch(each -> !each.name().matches("[^\\s\"'<>/=]+")) ? null : tag.attributes();
    }

    /** 属性 {@code name} の値を {@code value} にする（無ければ足す。空の値で足すと、名前だけを書く）。 */
    static Edited attribute(HtmlText in, HtmlText.Place at, String name, String value) {
        String html = in.text;
        HtmlText.Attribute old = find(at, name);
        if (old == null) return more(in, at, name + (value.isEmpty() ? "" : "=\"" + escaped(value, '"') + "\""));
        if (old.valueFrom() >= 0 && old.quote() != 0) return replaced(html, old.valueFrom(), old.valueTo(), escaped(value, old.quote()), at.from());
        return replaced(html, old.from(), old.to(), html.substring(old.from(), old.from() + name.length()) + "=\"" + escaped(value, '"') + "\"", at.from());
    }

    /** 開始タグの終わりに、書いたままの属性 {@code typed} を足す。 */
    static Edited more(HtmlText in, HtmlText.Place at, String typed) {
        List<HtmlText.Attribute> all = at.open().attributes();
        int to = all.isEmpty() ? at.open().nameTo() : all.getLast().to();
        return replaced(in.text, to, to, " " + typed.strip(), at.from());
    }

    /** 属性 {@code name} を外す（前の空白ごと）。 */
    static @Nullable Edited without(HtmlText in, HtmlText.Place at, String name) {
        HtmlText.Attribute old = find(at, name);
        if (old == null) return null;
        int from = old.from();
        while (Character.isWhitespace(in.text.charAt(from - 1))) from--;
        return replaced(in.text, from, old.to(), "", at.from());
    }

    static @Nullable HtmlText.Attribute find(HtmlText.Place at, String name) {
        return at.open().attributes().stream().filter(each -> each.name().equals(name)).findFirst().orElse(null);
    }

    /** 中身を、文字 {@code text} だけにする。 */
    static @Nullable Edited text(HtmlText in, HtmlText.Place at, String text) {
        boolean raw = at.open().name().equals("script") || at.open().name().equals("style");
        if (raw && text.toLowerCase(java.util.Locale.ROOT).contains("</" + at.open().name())) return null;
        return replaced(in.text, at.open().to(), at.inner(), raw ? text : escaped(text, '<'), at.from());
    }

    /** 要素の全体を、書いた HTML {@code html} に替える。 */
    static Edited outer(HtmlText in, HtmlText.Place at, String html) { return replaced(in.text, at.from(), at.to(), html, html.isBlank() ? -1 : at.from()); }

    /** 中身の終わりに、書いた HTML {@code html} を足す。改行して並べてあれば、同じように並べる。 */
    static Edited inside(HtmlText in, HtmlText.Place at, String html) {
        String text = in.text;
        int last = at.inner();
        while (last > at.open().to() && Character.isWhitespace(text.charAt(last - 1))) last--;
        if (text.substring(last, at.inner()).indexOf('\n') < 0) return replaced(text, at.inner(), at.inner(), html, at.inner());
        String own = indent(text, at.from()), line = last == at.open().to() ? own + (own.contains("\t") ? "\t" : "  ") : indent(text, startOfLast(in, at, last));
        String before = lineBreak(text) + line;
        return replaced(text, last, last, before + html, last + before.length());
    }

    /** 中身の終わり {@code last} の行の初めの要素か、その行。 */
    private static int startOfLast(HtmlText in, HtmlText.Place at, int last) {
        int from = in.startOf(last);
        return from > at.from() ? from : last;
    }

    /** 要素のすぐ後ろに、同じものをもう 1 つ書く（{@code id} は 2 つ書けないので、コピーからは外す）。 */
    static Edited twice(HtmlText in, HtmlText.Place at) {
        String text = in.text;
        StringBuilder copy = new StringBuilder(text.substring(at.from(), at.to()));
        for (HtmlText.Tag tag : in.tags(at).reversed()) {
            for (HtmlText.Attribute each : tag.attributes()) {
                if (!each.name().equals("id")) continue;
                int from = each.from();
                while (Character.isWhitespace(text.charAt(from - 1))) from--;
                copy.delete(from - at.from(), each.to() - at.from());
            }
        }
        String before = isAlone(text, at) ? lineBreak(text) + indent(text, at.from()) : "";
        return replaced(text, at.to(), at.to(), before + copy, at.to() + before.length());
    }

    /** 要素を消す。その行にほかの物が無ければ、行ごと。 */
    static Edited without(HtmlText in, HtmlText.Place at) {
        boolean alone = isAlone(in.text, at);
        return replaced(in.text, alone ? lineStart(in.text, at.from()) : at.from(), alone ? lineEnd(in.text, at.to()) : at.to(), "", -1);
    }

    // ------------------------------------------------------------------ 字

    private static Edited replaced(String html, int from, int to, String with, int at) { return new Edited(html.substring(0, from) + with + html.substring(to), at); }

    /** @param where 囲む引用符（要素の中身なら {@code <}） */
    private static String escaped(String value, char where) {
        String safe = MARK.matcher(value).replaceAll("&amp;").replace("\u00a0", "&nbsp;");
        return where == '"' ? safe.replace("\"", "&quot;") : where == '\'' ? safe.replace("'", "&#39;") : safe.replace("<", "&lt;");
    }

    private static int lineStart(String text, int at) { return text.lastIndexOf('\n', at - 1) + 1; }

    /** {@code at} のある行の終わり（改行の次）。 */
    private static int lineEnd(String text, int at) {
        int to = text.indexOf('\n', at);
        return to < 0 ? text.length() : to + 1;
    }

    /** 要素の始まる行と終わる行に、ほかの物が無いか。 */
    private static boolean isAlone(String text, HtmlText.Place at) { return isBlank(text, lineStart(text, at.from()), at.from()) && isBlank(text, at.to(), lineEnd(text, at.to())); }

    private static String indent(String text, int at) {
        int from = lineStart(text, at), to = from;
        while (to < text.length() && (text.charAt(to) == ' ' || text.charAt(to) == '\t')) to++;
        return text.substring(from, to);
    }

    private static boolean isBlank(String text, int from, int to) { return text.substring(from, to).isBlank(); }

    private static String lineBreak(String text) { return text.contains("\r\n") ? "\r\n" : "\n"; }
}
