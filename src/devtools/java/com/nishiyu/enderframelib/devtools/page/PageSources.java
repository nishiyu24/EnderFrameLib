package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.SourceFolders;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import org.jetbrains.annotations.Nullable;

/** ページが使っているファイルの、直せばページに出る場所。 */
public final class PageSources {
    private PageSources() {}

    /** ファイルの名前 → 場所（JAR や資源パックの中で、直せなければ null）。ページの HTML が初め。裏のスレッドから。 */
    public static Map<String, @Nullable Path> of(OpenPage page) {
        return OnGame.call(() -> now(page));
    }

    /** {@link #of} と同じ（Minecraft のスレッドから）。 */
    public static Map<String, @Nullable Path> now(OpenPage page) {
        SourceFolders written = SourceFolders.ofThisLaunch();
        Map<String, @Nullable Path> found = new LinkedHashMap<>();
        for (PageFiles.Used each : page.session().files().used()) if (each.file().at() != null) found.put(each.file().at(), file(each.file().at(), written));
        return found;
    }

    private static @Nullable Path file(String name, SourceFolders written) {
        if (PageFolder.names(name)) return McResourceText.folder().fileOf(name);
        ResourceLocation at = ResourceLocation.tryParse(name);
        Minecraft mc = Minecraft.getInstance();
        return at == null || mc == null ? null : mc.getResourceManager().getResource(at).map(found -> written.file(found, PackType.CLIENT_RESOURCES, at)).orElse(null);
    }
}
