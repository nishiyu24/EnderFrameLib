package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.EnderFrameLib;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * MOD の文書・テンプレート・{@code <link href>} の本文の名前（{@code ns:path}）の解決（M6f-7E。以前はエンジンの global の文脈の
 * 差し込み口〈データパック・クライアントの代替の読み口〉と {@code DocumentLoader} の既定の解決が担った）。
 *
 * <p>順: データパックの読み口（サーバー。{@link #datapack}）→ クライアントの読み口（{@link #client}）→ jar の
 * {@code /assets/<ns>/<path>}。各読み口は {@link McResources#around} で組み込みテーマと同梱の UI を包む。MOD のビューは
 * {@code View.Builder#resources} でこれを受け、サーバーのセッションは送る前に {@code <link>} の本文を引く。</p>
 */
public final class McResourceText {

    private static volatile @Nullable Function<String, String> datapack;
    private static volatile @Nullable Function<String, String> client;

    private McResourceText() {}

    /** データパックの読み口（データパックを読み込むたびに差し替える。null で外す）。 */
    public static void datapack(@Nullable Function<String, String> source) {
        datapack = source;
    }

    /** クライアントの資源の読み口（クライアントの起動が 1 回結ぶ。null で外す）。 */
    public static void client(@Nullable Function<String, String> source) {
        client = source;
    }

    /** {@code path} の本文（無ければ空。頁が使うはずのものなので、記録する）。 */
    public static String read(@Nullable String path) {
        String text = find(path);
        if (text.isEmpty() && path != null) EnderFrameLib.LOGGER.warn("Resource not found: {}", path.trim());
        return text;
    }

    /** {@link #read} と同じ（無いことがあるもの。記録しない）。 */
    public static String find(@Nullable String path) {
        if (path == null) return "";
        String clean = path.trim();
        String found = apply(datapack, clean);
        if (found.isEmpty()) found = apply(client, clean);
        if (!found.isEmpty()) return found;
        int colon = clean.indexOf(':');
        if (colon < 0) return "";
        String namespace = McResources.sanitizeNamespace(clean.substring(0, colon));
        String resourcePath = McResources.sanitizeResourcePath(clean.substring(colon + 1));
        if (namespace == null || resourcePath == null) return "";
        String fromJar = McResources.readClasspath("/assets/" + namespace + "/" + resourcePath);
        return fromJar != null ? fromJar : "";
    }

    private static String apply(@Nullable Function<String, String> source, String path) {
        if (source == null) return "";
        String s = source.apply(path);
        return s != null ? s : "";
    }
}
