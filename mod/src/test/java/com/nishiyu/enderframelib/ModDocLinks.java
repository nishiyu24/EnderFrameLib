package com.nishiyu.enderframelib;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown の文書の相対リンクの検査（実在しない・追跡対象外を指すリンク）。
 * M6f-7T で :core の {@code testFixtures}（{@code DocLinks}）への依存を外すため MOD 側に持つ。
 */
final class ModDocLinks {
    private static final Pattern LINK = Pattern.compile("(?<!!)\\[[^\\]\\n]*\\]\\(([^)\\s]+)\\)");
    private static final Pattern FENCE = Pattern.compile("(?m)^```.*?^```[ \\t]*$", Pattern.DOTALL);
    private static final Pattern INLINE_CODE = Pattern.compile("`[^`\\n]*`");

    static boolean untrackedCoreDoc(Path root, Path target) {
        Path rel = root.relativize(target.normalize());
        return rel.startsWith("core") && rel.getFileName().toString().endsWith(".md")
                && !rel.getFileName().toString().equals("README.md");
    }

    static List<String> broken(Path root, Path doc, String text) {
        List<String> bad = new ArrayList<>();
        String prose = INLINE_CODE.matcher(FENCE.matcher(text).replaceAll("")).replaceAll("");
        Matcher m = LINK.matcher(prose);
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
            if (!Files.exists(target)) {
                bad.add(root.relativize(doc) + ": " + href + "（存在しない）");
            } else if (target.startsWith(root) && untrackedCoreDoc(root, target)) {
                bad.add(root.relativize(doc) + ": " + href + "（追跡対象外の文書。clone した人の手元には無い）");
            }
        }
        return bad;
    }

    private ModDocLinks() {}
}
