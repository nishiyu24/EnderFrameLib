package com.nishiyu.enderframelib.devtools.page;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 頁の HTML の本文のうち、CSS の書いてある所（行つき）。文書の木には行が無いので、本文から探す。 */
final class PageText {
    /**
     * @param css    CSS の本文
     * @param line   その初めの行（1 から）
     * @param inline {@code style="…"} の中か（{@code <style>} なら偽）
     */
    record Css(String css, int line, boolean inline) {}

    /** コメント・スクリプト（読み飛ばす）、{@code <style>}（1 が中身）、ほかの開始タグ（2 が属性）。 */
    private static final Pattern PARTS = Pattern.compile("<!--.*?(?:-->|\\z)|<script\\b.*?(?:</script\\s*>|\\z)|<style\\b[^>]*>(.*?)(?:</style\\s*>|\\z)|<[a-z][^\\s/>]*((?:[^>\"']|\"[^\"]*+\"|'[^']*+')*+)>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern STYLE = Pattern.compile("(?:^|\\s)(?:[^\\s=\"']+\\s*=\\s*(?:\"[^\"]*+\"|'[^']*+'|[^\\s\"']+)\\s+)*?style\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", Pattern.CASE_INSENSITIVE);

    private PageText() {}

    static List<Css> css(String html) {
        List<Css> found = new ArrayList<>();
        Lines lines = new Lines(html);
        for (Matcher part = PARTS.matcher(html); part.find(); ) {
            if (part.group(1) != null) found.add(new Css(part.group(1), lines.of(part.start(1)), false));
            if (part.group(2) == null) continue;
            Matcher style = STYLE.matcher(part.group(2));
            if (!style.find()) continue;
            int group = style.group(1) != null ? 1 : 2;
            found.add(new Css(style.group(group).replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&"), lines.of(part.start(2) + style.start(group)), true));
        }
        return found;
    }

    /** 本文 {@code text} で、初めて {@code what} が出る行（無ければ 0）。 */
    static int lineOf(String text, String what) {
        int at = what.isEmpty() ? -1 : text.indexOf(what);
        return at < 0 ? 0 : new Lines(text).of(at);
    }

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
