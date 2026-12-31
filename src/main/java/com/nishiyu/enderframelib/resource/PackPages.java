package com.nishiyu.enderframelib.resource;

import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.packs.resources.ResourceManager;

/** MOD と資源パックに入っているページの一覧（ゲームのフォルダーに置いたページは {@link PageFolder#pages}）。 */
public final class PackPages {
    private static final String FOLDER = "enderframe_ui", ENDING = ".html";

    private PackPages() {}

    /** ページの名前（{@code mymod:shop}。名前の順）→ 入っているパックの ID。 */
    public static Map<String, String> of(ResourceManager resources) {
        Map<String, String> pages = new TreeMap<>();
        resources.listResources(FOLDER, file -> file.getPath().endsWith(ENDING)).forEach((file, from) -> {
            String path = file.getPath();
            pages.put(file.getNamespace() + ":" + path.substring(FOLDER.length() + 1, path.length() - ENDING.length()), from.sourcePackId());
        });
        return pages;
    }
}
