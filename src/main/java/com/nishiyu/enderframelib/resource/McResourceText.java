package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.EnderFrameLib;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * MOD の文書・テンプレート・{@code <link href>} の本文の名前（{@code ns:path}）の解決（M6f-7E。以前はエンジンの global の文脈の
 * 差し込み口〈データパック・クライアントの代替の読み口〉と {@code DocumentLoader} の既定の解決が担った）。
 *
 * <p>順: ゲームのフォルダーに置いたページ（{@link #folder}。{@code pages:…} だけ）→ データパックの読み口（サーバー。{@link #datapack}）→ クライアントの読み口（{@link #client}）→ jar の
 * {@code /assets/<ns>/<path>}。各読み口は {@link McResources#around} で組み込みテーマと同梱の UI を包む。MOD のビューは
 * {@code View.Builder#resources} でこれを受け、サーバーのセッションは送る前に {@code <link>} の本文を引く。</p>
 */
public final class McResourceText {

    private static volatile @Nullable Function<String, SourcedText> datapack;
    private static volatile @Nullable Function<String, SourcedText> client;
    private static volatile PageFolder folder = PageFolder.NONE;

    private McResourceText() {}

    /** データパックの読み口（データパックを読み込むたびに差し替える。null で外す）。 */
    public static void datapack(@Nullable Function<String, SourcedText> source) {
        datapack = source;
    }

    /** クライアントの資源の読み口（クライアントの起動が 1 回結ぶ。null で外す）。 */
    public static void client(@Nullable Function<String, SourcedText> source) {
        client = source;
    }

    /** ゲームのフォルダーに置いたページ（起動が 1 回結ぶ。null で外す）。 */
    public static void folder(@Nullable PageFolder pages) { folder = pages != null ? pages : PageFolder.NONE; }

    public static PageFolder folder() { return folder; }

    /** ファイル {@code at} に書いてある名前 {@code name} の本文。相対の名前は {@code at} から見て引き、無ければ、書いてあるままの名前で引く。 */
    public static SourcedText find(@Nullable String at, String name) {
        String full = PageNames.from(at, name);
        SourcedText found = full.equals(name) ? SourcedText.NONE : find(full);
        return found.isEmpty() ? find(name) : found;
    }

    /** {@code path} の本文と出どころ（無ければ {@link SourcedText#NONE}。ページが使うはずのものなので、記録する）。 */
    public static SourcedText read(@Nullable String path) {
        SourcedText text = find(path);
        if (text.isEmpty() && path != null) EnderFrameLib.LOGGER.warn("Resource not found: {}", path.trim());
        return text;
    }

    /** {@link #read} と同じ（無いことがあるもの。記録しない）。 */
    public static SourcedText find(@Nullable String path) {
        if (path == null) return SourcedText.NONE;
        String clean = path.trim();
        SourcedText found = folder.text(clean);
        if (found.isEmpty()) found = apply(datapack, clean);
        if (found.isEmpty()) found = apply(client, clean);
        if (!found.isEmpty()) return found;
        int colon = clean.indexOf(':');
        if (colon < 0) return SourcedText.NONE;
        String namespace = McResources.sanitizeNamespace(clean.substring(0, colon));
        String resourcePath = McResources.sanitizeResourcePath(clean.substring(colon + 1));
        if (namespace == null || resourcePath == null) return SourcedText.NONE;
        return SourcedText.own(McResources.readClasspath("/assets/" + namespace + "/" + resourcePath), namespace + ":" + resourcePath);
    }

    private static SourcedText apply(@Nullable Function<String, SourcedText> source, String path) {
        SourcedText text = source == null ? null : source.apply(path);
        return text != null ? text : SourcedText.NONE;
    }
}
