package com.nishiyu.enderframelib.devtools.page;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** ページの HTML の本文のうち、CSS の書いてある所（行つき）。文書の木には行が無いので、本文から探す。 */
final class PageText {
    /**
     * @param css    CSS の本文
     * @param line   その初めの行（1 から）
     * @param inline {@code style="…"} の中か（{@code <style>} なら偽）
     * @param from   HTML の中の初めの場所
     * @param to     終わりの次の場所
     */
    record Css(String css, int line, boolean inline, int from, int to) {}

    /** コメント・スクリプト（読み飛ばす）、{@code <style>}（1 が中身）、ほかの開始タグ（2 が属性）。 */
    private static final Pattern PARTS = Pattern.compile("<!--.*?(?:-->|\\z)|<script\\b.*?(?:</script\\s*>|\\z)|<style\\b[^>]*>(.*?)(?:</style\\s*>|\\z)|<[a-z][^\\s/>]*((?:[^>\"']|\"[^\"]*+\"|'[^']*+')*+)>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern STYLE = Pattern.compile("(?:^|\\s)(?:[^\\s=\"']+\\s*=\\s*(?:\"[^\"]*+\"|'[^']*+'|[^\\s\"']+)\\s+)*?style\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", Pattern.CASE_INSENSITIVE);

    /** 属性の値の中の字 → 書き方。 */
    private static final Map<String, String> MARKS = Map.of("\"", "&quot;", "'", "&#39;", "&", "&amp;");

    private PageText() {}

    static List<Css> css(String html) {
        List<Css> found = new ArrayList<>();
        Lines lines = new Lines(html);
        for (Matcher part = PARTS.matcher(html); part.find(); ) {
            if (part.group(1) != null) found.add(new Css(part.group(1), lines.of(part.start(1)), false, part.start(1), part.end(1)));
            if (part.group(2) == null) continue;
            Matcher style = STYLE.matcher(part.group(2));
            if (!style.find()) continue;
            int group = style.group(1) != null ? 1 : 2;
            int from = part.start(2) + style.start(group);
            found.add(new Css(plain(style.group(group), new int[style.group(group).length() + 1]), lines.of(from), true, from, part.start(2) + style.end(group)));
        }
        return found;
    }

    /** 属性の値を、読んだ形にする。{@code raw} には、読んだ形の {@code i} 番目の字の、書いてある所を入れる。 */
    private static String plain(String written, int[] raw) {
        StringBuilder read = new StringBuilder();
        for (int at = 0; at < written.length(); ) {
            raw[read.length()] = at;
            Map.Entry<String, String> mark = null;
            for (Map.Entry<String, String> each : MARKS.entrySet()) if (written.startsWith(each.getValue(), at)) mark = each;
            read.append(mark == null ? written.substring(at, at + 1) : mark.getKey());
            at += mark == null ? 1 : mark.getValue().length();
        }
        raw[read.length()] = written.length();
        return read.toString();
    }

    /** {@code html} の、{@code at} の CSS を {@code css} に替えたもの。替わらない所は、書き方もそのまま。 */
    static String replaced(String html, Css at, String css) {
        String head = html.substring(0, at.from), written = html.substring(at.from, at.to), tail = html.substring(at.to);
        if (!at.inline) return head + css + tail;
        int[] raw = new int[written.length() + 1];
        plain(written, raw);
        int most = Math.min(css.length(), at.css.length()), same = 0, end = 0;
        while (same < most && css.charAt(same) == at.css.charAt(same)) same++;
        while (end < most - same && css.charAt(css.length() - 1 - end) == at.css.charAt(at.css.length() - 1 - end)) end++;
        String fresh = css.substring(same, css.length() - end).replace("&", "&amp;").replace("\"", "&quot;").replace("'", tail.startsWith("'") ? "&#39;" : "'");
        return head + written.substring(0, raw[same]) + fresh + written.substring(raw[at.css.length() - end]) + tail;
    }

    /** 本文 {@code text} で、初めて {@code what} が出る行（無ければ 0）。 */
    static int lineOf(String text, String what) {
        int at = what.isEmpty() ? -1 : text.indexOf(what);
        return at < 0 ? 0 : new Lines(text).of(at);
    }

    /** 本文 {@code text} の {@code at} 文字目の行。 */
    static int lineAt(String text, int at) { return new Lines(text).of(at); }

    /** 前から順に聞く、行の数え。 */
    private static final class Lines {
        private final String text;
        private int at, line = 1;

        Lines(String text) { this.text = text; }

        int of(int offset) {
            for (; at < offset; at++) if (text.charAt(at) == '\n') line++;
            return line;
        }
    }
}
