package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.resource.MarkdownPage;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.McResources;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.SourceFolders;
import com.nishiyu.enderframelib.resource.SourcedText;
import com.nishiyu.enderframelib.server.state.PageText;
import com.nishiyu.enderframelib.server.state.UIStateManager;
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
import java.util.stream.Stream;

/**
 * データパック内の "data/<namespace>/enderframe_ui/<path>.html" (.htm / .md / .css) を読み込み、
 * コマンドやスクリプトから ID ("namespace:path") で呼び出せるようにするマネージャー。サーバーのゲームのフォルダーに置いたページ（{@link PageFolder}）も、
 * ここから引く。同じ名前なら、置いた方。
 */
public class EnderFrameDataPackManager extends SimplePreparableReloadListener<Map<ResourceLocation, SourcedText>> {

    private static final String FOLDER = "enderframe_ui";
    /** 生の ID（{@code enderframe_ui/foo.html}）と短縮 ID（{@code foo}）の両方をキーに持つ。 */
    private static final Map<ResourceLocation, SourcedText> LOADED_UIS = new ConcurrentHashMap<>();

    private static final SourceFolders SOURCES = SourceFolders.ofThisLaunch();

    @Override
    protected @NotNull Map<ResourceLocation, SourcedText> prepare(@NotNull ResourceManager resourceManager, @NotNull ProfilerFiller profiler) {
        return readAll(resourceManager);
    }

    /** 今のデータパックのページと CSS（どのスレッドからでもよい）。 */
    static Map<ResourceLocation, SourcedText> readAll(ResourceManager resourceManager) {
        Map<ResourceLocation, SourcedText> map = new ConcurrentHashMap<>();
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

                if (cleanPath.endsWith(".md")) content = MarkdownPage.html(content);

                SourcedText page = new SourcedText(content, PageOrigin.of(entry.getValue()), rawLoc.toString());
                map.put(rawLoc, page);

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
                map.put(shortId, page);
            } catch (Exception e) {
                EnderFrameLib.LOGGER.error("Failed to load EnderFrame UI datapack resource: {}", rawLoc, e);
            }
        }
        return map;
    }

    @Override
    protected void apply(@NotNull Map<ResourceLocation, SourcedText> prepared, @NotNull ResourceManager resourceManager, @NotNull ProfilerFiller profiler) {
        load(prepared);
        // MOD の資源の名前の解決へデータパックの読み口を渡す（組み込みテーマと jar に同梱した UI は McResources が包む。M6a-3・M6f-7E）
        McResourceText.datapack(McResources.around(EnderFrameDataPackManager::find, !com.nishiyu.enderframelib.loader.Loader.client()));
        EnderFrameLib.LOGGER.info("Loaded {} EnderFrame UI entries from datapacks.", entryCount());
    }

    /** 読んだものに入れ替える。開いているページを読み直すのは {@link UIStateManager#readPagesAgain}。 */
    static void load(Map<ResourceLocation, SourcedText> files) {
        LOADED_UIS.keySet().retainAll(files.keySet());
        LOADED_UIS.putAll(files);
        PageText.forgetAll();
    }

    static boolean isLoaded(Map<ResourceLocation, SourcedText> files) {
        return LOADED_UIS.equals(files);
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
        SourcedText page = id == null ? null : find(id);
        return page != null ? page.text() : null;
    }

    public static String getHtml(String idStr) {
        SourcedText page = find(idStr);
        return page != null ? page.text() : null;
    }

    /** {@code idStr} のページか CSS と、その出どころ（無ければ null）。1 人で遊ぶワールドでは、クライアントもここから読む。 */
    static SourcedText find(String idStr) {
        ResourceLocation id = idStr == null || idStr.isEmpty() ? null : ResourceLocation.tryParse(idStr.trim());
        return id != null ? find(id) : null;
    }

    static SourcedText find(ResourceLocation id) {
        SourcedText placed = PageFolder.names(id.toString()) ? McResourceText.folder().text(id.toString()) : SourcedText.NONE;
        return placed.isEmpty() ? LOADED_UIS.get(id) : placed;
    }

    public static Collection<ResourceLocation> getAvailableShortIds() {
        return Stream.concat(McResourceText.folder().pages().stream(), LOADED_UIS.keySet().stream()
                .filter(loc -> !loc.getPath().startsWith(FOLDER + "/") && !loc.getPath().endsWith(".css"))).distinct().toList();
    }
}