package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.resource.SourceFolders;
import com.nishiyu.enderframelib.server.state.PageText;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import io.github.bulixengine.host.DocumentTransform;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * データパック内の "data/<namespace>/enderframe_ui/<path>.html" (.htm / .md / .css) を読み込み、
 * コマンドやスクリプトから ID ("namespace:path") で呼び出せるようにするマネージャー
 */
public class EnderFrameDataPackManager extends SimplePreparableReloadListener<Map<ResourceLocation, String>> {

    private static final String FOLDER = "enderframe_ui";
    /** 生の ID（{@code enderframe_ui/foo.html}）と短縮 ID（{@code foo}）の両方をキーに持つ。 */
    private static final Map<ResourceLocation, String> LOADED_UIS = new ConcurrentHashMap<>();

    private static final SourceFolders SOURCES = SourceFolders.ofThisLaunch();

    @Override
    protected @NotNull Map<ResourceLocation, String> prepare(@NotNull ResourceManager resourceManager, @NotNull ProfilerFiller profiler) {
        return readAll(resourceManager);
    }

    /** 今のデータパックの頁と CSS（どのスレッドからでもよい）。 */
    static Map<ResourceLocation, String> readAll(ResourceManager resourceManager) {
        Map<ResourceLocation, String> map = new ConcurrentHashMap<>();
        Map<ResourceLocation, Resource> resources = resourceManager.listResources(FOLDER,
                loc -> loc.getPath().endsWith(".html")
                        || loc.getPath().endsWith(".htm")
                        || loc.getPath().endsWith(".md")
                        || loc.getPath().endsWith(".css"));

        for (Map.Entry<ResourceLocation, Resource> entry : resources.entrySet()) {
            ResourceLocation rawLoc = entry.getKey();
            try {
                String content = SOURCES.text(entry.getValue(), PackType.SERVER_DATA, rawLoc);
                String cleanPath = rawLoc.getPath();

                if (cleanPath.endsWith(".md")) content = markdownPage(content);

                map.put(rawLoc, content);

                // "enderframe_ui/foo.html" -> "namespace:foo" でも引けるように正規化登録
                if (cleanPath.startsWith(FOLDER + "/")) {
                    cleanPath = cleanPath.substring(FOLDER.length() + 1);
                }
                if (cleanPath.endsWith(".html")) {
                    cleanPath = cleanPath.substring(0, cleanPath.length() - 5);
                } else if (cleanPath.endsWith(".htm")) {
                    cleanPath = cleanPath.substring(0, cleanPath.length() - 4);
                } else if (cleanPath.endsWith(".md")) {
                    cleanPath = cleanPath.substring(0, cleanPath.length() - 3);
                }
                ResourceLocation shortId = ResourceLocation.fromNamespaceAndPath(rawLoc.getNamespace(), cleanPath);
                map.put(shortId, content);
            } catch (Exception e) {
                EnderFrameLib.LOGGER.error("Failed to load EnderFrame UI datapack resource: {}", rawLoc, e);
            }
        }
        return map;
    }

    @Override
    protected void apply(@NotNull Map<ResourceLocation, String> prepared, @NotNull ResourceManager resourceManager, @NotNull ProfilerFiller profiler) {
        load(prepared);
        // MOD の資源の名前の解決へデータパックの読み口を渡す（組み込みテーマと jar に同梱した UI は McResources が包む。M6a-3・M6f-7E）
        com.nishiyu.enderframelib.resource.McResourceText.datapack(com.nishiyu.enderframelib.resource.McResources.around(
                EnderFrameDataPackManager::getHtml, !net.neoforged.fml.loading.FMLEnvironment.dist.isClient()));
        EnderFrameLib.LOGGER.info("Loaded {} EnderFrame UI entries from datapacks.", entryCount());
    }

    /** 読んだものに入れ替える。開いている頁を読み直すのは {@link UIStateManager#readPagesAgain}。 */
    static void load(Map<ResourceLocation, String> files) {
        LOADED_UIS.keySet().retainAll(files.keySet());
        LOADED_UIS.putAll(files);
        PageText.forgetAll();
    }

    static boolean isLoaded(Map<ResourceLocation, String> files) {
        return LOADED_UIS.equals(files);
    }

    /**
     * データパックの Markdown（{@code .md}）を、MOD のダークテーマのパネルに入れた 1 枚の HTML の頁にする。変換はエンジンの公式の
     * Markdown の変換（{@link DocumentTransform#markdown()}。M6f-5B）。
     */
    private static final DocumentTransform MARKDOWN = DocumentTransform.markdown();

    static String markdownPage(String markdown) {
        return """
                <html>
                <head><link rel="stylesheet" href="enderframelib:dark.css"></head>
                <body style="padding: 16px;">
                    <article class="mc-panel markdown-body" style="max-width: 780px; margin: 0 auto;">
                """
                + MARKDOWN.toHtml(markdown)
                + """
                    </article>
                </body>
                </html>
                """;
    }

    /** 読み込んだファイル数（生 ID の数）。 */
    static int entryCount() {
        return (int) LOADED_UIS.keySet().stream()
                .filter(loc -> loc.getPath().startsWith(FOLDER + "/"))
                .count();
    }

    /** サーバー停止時に読み込み済みリソースを捨てる（I-6）。 */
    static void clearAll() {
        LOADED_UIS.clear();
    }

    public static String getHtml(ResourceLocation id) {
        if (id == null) return null;
        return LOADED_UIS.get(id);
    }

    public static String getHtml(String idStr) {
        if (idStr == null || idStr.isEmpty()) return null;
        try {
            return LOADED_UIS.get(ResourceLocation.parse(idStr.trim()));
        } catch (Exception e) {
            return null;
        }
    }

    public static Collection<ResourceLocation> getAvailableShortIds() {
        return LOADED_UIS.keySet().stream()
                .filter(loc -> !loc.getPath().startsWith(FOLDER + "/") && !loc.getPath().endsWith(".css"))
                .toList();
    }
}