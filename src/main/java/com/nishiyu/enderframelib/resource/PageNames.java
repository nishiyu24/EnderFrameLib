package com.nishiyu.enderframelib.resource;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/** ページに書いてある名前（{@code <link href>}・{@code <img src>}・CSS の {@code url()}）の読み方（EF11-1）。 */
public final class PageNames {
    /** サーバーから届けてよい画像（EF11-5）。ページが描ける形式だけ。 */
    private static final List<String> IMAGES = List.of(".png", ".jpg", ".jpeg", ".gif", ".svg");

    private PageNames() {}

    /** ページが描ける画像の名前か。 */
    public static boolean isImage(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return IMAGES.stream().anyMatch(lower::endsWith);
    }

    /**
     * {@code name} を、ページのファイル {@code at}（{@code ns:ui/shop.html}）から見た名前にする: {@code shop.css} は {@code ns:ui/shop.css}、
     * {@code ../a.png} は {@code ns:a.png}、{@code /a.png} は {@code ns:a.png}。{@code ns:…}・{@code https:}・{@code data:} のような名前と、
     * どこから読んだか分からないページの名前、名前空間の外へ出る名前は、そのまま返す。
     */
    public static String from(@Nullable String at, String name) {
        int colon = at == null ? -1 : at.indexOf(':');
        String wanted = name.trim();
        if (colon < 0 || wanted.isEmpty() || wanted.indexOf(':') >= 0 || wanted.startsWith("//") || wanted.startsWith("#")) return name;
        for (char end : new char[]{'#', '?'}) if (wanted.indexOf(end) >= 0) wanted = wanted.substring(0, wanted.indexOf(end));
        Deque<String> parts = new ArrayDeque<>();
        if (!wanted.startsWith("/")) {
            String[] page = at.substring(colon + 1).split("/");
            for (int i = 0; i < page.length - 1; i++) parts.addLast(page[i]);
        }
        for (String part : wanted.split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (!part.equals("..")) parts.addLast(part);
            else if (parts.pollLast() == null) return name;
        }
        return parts.isEmpty() ? name : at.substring(0, colon + 1) + String.join("/", parts);
    }
}
