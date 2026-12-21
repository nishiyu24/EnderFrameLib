package com.nishiyu.enderframelib;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown・HTML 文書の相対リンクの検査（実在しない・MOD のディレクトリの外を指すリンク）。
 * M6f-7T で :core の {@code testFixtures}（{@code DocLinks}）への依存を外すため MOD 側に持つ。MOD は単独のビルドなので（M6f-7H-5）、
 * エンジンの文書へは相対パスでなく URL で張る（MOD だけを取り出した作業場所では相対パスの先が無い）。
 */
final class ModDocLinks {
    private static final Pattern LINK = Pattern.compile("(?<!!)\\[[^\\]\\n]*\\]\\(([^)\\s]+)\\)");
    private static final Pattern HTML_LINK = Pattern.compile("(?i)<(?:a|link|img)\\b[^>]*?\\s(?:href|src)\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern FENCE = Pattern.compile("(?m)^```.*?^```[ \\t]*$", Pattern.DOTALL);
    private static final Pattern INLINE_CODE = Pattern.compile("`[^`\\n]*`");

    static List<String> broken(Path root, Path doc, String text) {
        List<String> bad = new ArrayList<>();
        boolean html = doc.toString().endsWith(".html");
        Matcher m = html ? HTML_LINK.matcher(text)
                : LINK.matcher(INLINE_CODE.matcher(FENCE.matcher(text).replaceAll("")).replaceAll(""));
        while (m.find()) {
            String href = m.group(1);
            String lower = href.toLowerCase(Locale.ROOT);
            if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:") || href.startsWith("#")) continue;
            String file = href;
            int hash = file.indexOf('#');
            if (hash >= 0) file = file.substring(0, hash);
            if (file.isEmpty()) continue;
            if (lower.startsWith("file:")) {
                bad.add(root.relativize(doc) + ": " + href + "（マシン固有の絶対パス）");
                continue;
            }
            Path target = doc.getParent().resolve(file.replace("%20", " ")).normalize();
            if (!target.startsWith(root.normalize())) {
                bad.add(root.relativize(doc) + ": " + href + "（MOD のディレクトリの外。エンジンの文書は URL で張る）");
            } else if (!Files.exists(target)) {
                bad.add(root.relativize(doc) + ": " + href + "（存在しない）");
            }
        }
        return bad;
    }

    private ModDocLinks() {}
}
