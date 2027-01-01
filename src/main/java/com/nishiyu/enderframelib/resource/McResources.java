package com.nishiyu.enderframelib.resource;

import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * MOD が同梱する資源の名前の解決: 組み込みテーマ（{@code enderframelib:dark.css}・{@code theme/dark.css}）と、データパックの形で
 * 同梱した UI（{@code ns:path} → {@code /data/<ns>/enderframe_ui/<path>}）。以前は :core の {@code DocumentLoader} の既定の解決に
 * あった（計画書 M6a-3）。MOD は資源の代替の読み口（データパック・クライアント）をこれで包む。
 */
public final class McResources {
    /** 組み込みテーマの名前（EF15-2）。見比べるページと、開発キットの書き出しも同じ並び。 */
    public static final java.util.List<String> THEMES = java.util.List.of("dark", "light", "vanilla", "stone", "oak", "copper", "nether", "ender", "brass", "slate", "forest", "paper",
            "blueprint", "terminal", "sakura", "contrast");
    /** Minecraft の画面の部品（{@link #THEME_GAME}）を使うテーマ。 */
    private static final java.util.Set<String> GAME_THEMES = java.util.Set.of("vanilla", "stone");
    /** Minecraft の書体で組むテーマ（{@link #THEME_PIXEL}）。 */
    private static final java.util.Set<String> PIXEL_THEMES = java.util.Set.of("vanilla", "stone", "oak", "copper", "nether", "ender");

    /** 全てのテーマに共通の見た目（クラスと、ふつうの要素）。 */
    private static final String THEME_CLASSES = "/assets/enderframelib/css/theme-classes.css";
    /** Minecraft の書体の大きさと行の高さ。 */
    private static final String THEME_PIXEL = "/assets/enderframelib/css/theme-pixel.css";
    /** Minecraft のボタン・入力欄・ツールチップなど。 */
    private static final String THEME_GAME = "/assets/enderframelib/css/theme-game.css";

    /** 組み込みテーマの本文（起動のときに読む。1 つ 20 KB 足らず）。 */
    private static final Map<String, String> THEME_TEXT = loadThemes();

    private McResources() {}

    private static Map<String, String> loadThemes() {
        Map<String, String> m = new java.util.HashMap<>();
        String classes = readClasspath(THEME_CLASSES), pixel = readClasspath(THEME_PIXEL), game = readClasspath(THEME_GAME);
        for (String name : THEMES) {
            String css = readClasspath("/assets/enderframelib/css/theme/" + name + ".css");
            if (classes != null && css != null && !css.isEmpty()) m.put(name, classes + (PIXEL_THEMES.contains(name) ? pixel : "") + (GAME_THEMES.contains(name) ? game : "") + css); // 変数と飾りを持つ、テーマのほうが後
        }
        return Map.copyOf(m);
    }

    /** 組み込みテーマを指す名前なら本文、違えば null。 */
    public static String theme(String href) {
        if (href == null) return null;
        String lower = href.toLowerCase(Locale.ROOT).trim();
        for (String name : THEMES) {
            if (lower.endsWith("theme/" + name + ".css") || lower.endsWith("themes/" + name + ".css")
                    || lower.equals("enderframelib:" + name + ".css")) {
                return THEME_TEXT.get(name);
            }
        }
        return null;
    }

    /** データパックの形で jar に同梱した UI（{@code ns:path} → {@code /data/<ns>/enderframe_ui/<path>}）の本文。無ければ null。 */
    public static String bundledUi(String path) {
        if (path == null) return null;
        String clean = path.trim();
        int colon = clean.indexOf(':');
        if (colon < 0) return null;
        String namespace = sanitizeNamespace(clean.substring(0, colon));
        String resourcePath = sanitizeResourcePath(clean.substring(colon + 1));
        if (namespace == null || resourcePath == null) return null;
        return readClasspath("/data/" + namespace + "/enderframe_ui/" + resourcePath);
    }

    /**
     * 代替の読み口を包む: 組み込みテーマ → {@code next} → （{@code bundledAfter} なら）同梱の UI の順に引き、最初に本文があったものを返す
     * （無ければ空）。以前の :core の既定の解決の順（テーマ → データパック → クライアント → 同梱の UI）を保つため、クライアントの読み口を包む
     * ときと、クライアントの読み口が無い専用サーバーのデータパックの読み口を包むときだけ同梱の UI を引く。
     */
    public static Function<String, SourcedText> around(Function<String, SourcedText> next, boolean bundledAfter) {
        return path -> {
            String themed = theme(path);
            if (themed != null) return SourcedText.own(themed);
            SourcedText found = next.apply(path);
            if (found != null && !found.isEmpty()) return found;
            return bundledAfter ? SourcedText.own(bundledUi(path), path) : SourcedText.NONE;
        };
    }

    private static final java.util.regex.Pattern SAFE_NAMESPACE = java.util.regex.Pattern.compile("[a-z0-9_.-]{1,64}");
    private static final java.util.regex.Pattern SAFE_RESOURCE_PATH = java.util.regex.Pattern.compile("[a-zA-Z0-9_./-]{1,256}");

    /** 資源の名前空間（小文字・数字・{@code _.-} の 64 文字まで。違えば null）。M6f-7E で :core の {@code DocumentLoader} から移した。 */
    public static String sanitizeNamespace(String raw) {
        if (raw == null) return null;
        String value = raw.trim().toLowerCase(Locale.ROOT);
        return SAFE_NAMESPACE.matcher(value).matches() ? value : null;
    }

    /** 資源のパス（先頭の {@code /} を除き、{@code .}・{@code ..}・空の区切りを断る。違えば null）。 */
    public static String sanitizeResourcePath(String raw) {
        if (raw == null) return null;
        String value = raw.trim().replace('\\', '/');
        while (value.startsWith("/")) value = value.substring(1);
        if (value.isEmpty() || !SAFE_RESOURCE_PATH.matcher(value).matches()) return null;
        for (String segment : value.split("/")) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) return null;
        }
        return value;
    }

    /** jar の資源 {@code absolutePath} の本文（無ければ null）。 */
    public static String readClasspath(String absolutePath) {
        try (java.io.InputStream is = McResources.class.getResourceAsStream(absolutePath)) {
            if (is != null) return new String(is.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            com.nishiyu.enderframelib.EnderFrameLib.LOGGER.warn("リソースの読み込みに失敗しました: {} ({})", absolutePath, e.getMessage());
        }
        return null;
    }
}
