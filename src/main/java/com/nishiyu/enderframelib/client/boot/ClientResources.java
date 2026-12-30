package com.nishiyu.enderframelib.client.boot;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.McResources;
import com.nishiyu.enderframelib.resource.SourceFolders;
import java.io.IOException;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;

/** 頁が名前で読む HTML・CSS の、クライアントでの引き方: 資源パック（開発の起動ではソースのフォルダー）、無ければ jar の {@code assets}。 */
final class ClientResources {
    private final SourceFolders sources = SourceFolders.ofThisLaunch();

    private ClientResources() {}

    /** スタイルシートとテンプレートを、ここから読ませる（クライアントの起動で 1 度呼ぶ）。 */
    static void connect() {
        ClientResources resources = new ClientResources();
        McResourceText.client(McResources.around(path -> resources.text(path).orElse(""), true)); // 組み込みの見た目と、jar に同梱した UI も引ける
        ClientTemplateManager.clearSources();
        ClientTemplateManager.addSource(id -> resources.text(id).orElse(null));
    }

    private Optional<String> text(String name) {
        ResourceLocation loc = ResourceLocation.tryParse(name);
        if (loc == null) return Optional.empty();
        try {
            Optional<Resource> found = Minecraft.getInstance().getResourceManager().getResource(loc);
            if (found.isPresent()) return Optional.of(sources.text(found.get(), PackType.CLIENT_RESOURCES, loc));
        } catch (IOException | RuntimeException e) {
            EnderFrameLib.LOGGER.debug("Resource manager could not read {}: {}", loc, e.getMessage());
        }
        return Optional.ofNullable(McResources.readClasspath("/assets/" + loc.getNamespace() + "/" + loc.getPath()));
    }
}
