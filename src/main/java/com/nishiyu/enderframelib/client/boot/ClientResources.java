package com.nishiyu.enderframelib.client.boot;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.McResources;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.SourceFolders;
import com.nishiyu.enderframelib.resource.SourcedText;
import java.io.IOException;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/** ページが名前で読む HTML・CSS の、クライアントでの引き方: 資源パック（開発の起動ではソースのフォルダー）、無ければ jar の {@code assets}。 */
final class ClientResources {
    private ClientResources() {}

    /** スタイルシートとテンプレートを、ここから読ませる（クライアントの起動で 1 度呼ぶ）。 */
    static void connect() {
        SourceFolders sources = SourceFolders.ofThisLaunch();
        Function<String, SourcedText> packs = name -> read(Minecraft.getInstance().getResourceManager(), sources, name);
        McResourceText.client(McResources.around(packs, true)); // 組み込みの見た目と、jar に同梱した UI も引ける
        ClientTemplateManager.clearSources();
        ClientTemplateManager.addSource(packs);
    }

    static SourcedText read(ResourceManager packs, SourceFolders sources, String name) {
        ResourceLocation loc = ResourceLocation.tryParse(name);
        if (loc == null) return SourcedText.NONE;
        try {
            Optional<Resource> found = packs.getResource(loc);
            if (found.isPresent()) return new SourcedText(sources.text(found.get(), PackType.CLIENT_RESOURCES, loc), PageOrigin.of(found.get()), loc.toString());
        } catch (IOException | RuntimeException e) {
            EnderFrameLib.LOGGER.debug("Resource manager could not read {}: {}", loc, e.getMessage());
        }
        return SourcedText.own(McResources.readClasspath("/assets/" + loc.getNamespace() + "/" + loc.getPath()), loc.toString());
    }
}
