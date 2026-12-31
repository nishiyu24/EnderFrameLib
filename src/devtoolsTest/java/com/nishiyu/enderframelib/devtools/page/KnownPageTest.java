package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.SourcedText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 入っているページの一覧（EF13-3）。 */
class KnownPageTest {
    @AfterEach
    void stop() {
        McResourceText.folder(null);
        McResourceText.client(null);
    }

    private static void write(Path file, String text) throws IOException { Files.writeString(Files.createDirectories(file.getParent()).resolve(file.getFileName()), text); }

    private static PathPackResources pack(Path at, String id) { return new PathPackResources(new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, java.util.Optional.empty()), at); }

    @Test
    @DisplayName("MOD・資源パック・フォルダー・データパックのページが、名前の順に、どこのものかと一緒に並ぶ。ページでない物は並ばない")
    void listsEveryPage(@TempDir Path game) throws IOException {
        Path mod = game.resolve("mod"), pack = game.resolve("pack");
        write(mod.resolve("assets/mymod/enderframe_ui/shop.html"), "<p>mod</p>");
        write(mod.resolve("assets/mymod/enderframe_ui/sub/deep.html"), "<p>deep</p>");
        write(mod.resolve("assets/mymod/enderframe_ui/shop.css"), "p{}");
        write(mod.resolve("assets/mymod/other/page.html"), "<p>not a page</p>");
        write(pack.resolve("assets/mymod/enderframe_ui/shop.html"), "<p>pack</p>");
        write(game.resolve("enderframelib/pages/my.html"), "<p>{{gold}}</p>");
        PageFolder folder = PageFolder.in(game);
        try (var packs = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, List.of(pack(mod, "mod/mymod"), pack(pack, "file/pack")))) {
            List<KnownPage> all = KnownPage.all(packs, folder, List.of(ResourceLocation.parse("mymod:shop"), ResourceLocation.parse("a:server"), ResourceLocation.parse("pages:my")));
            assertEquals(List.of(new KnownPage("a:server", true, "data"), new KnownPage("mymod:shop", false, "file/pack"), new KnownPage("mymod:shop", true, "data"),
                    new KnownPage("mymod:sub/deep", false, "mod/mymod"), new KnownPage("pages:my", false, "enderframelib/pages")), all, "上に重なったパックの物。フォルダーのページは 1 度だけ");
            assertEquals(all.size(), all.stream().map(KnownPage::key).distinct().count());
        }
        McResourceText.folder(folder);
        McResourceText.client(name -> name.equals("mymod:enderframe_ui/shop.html") ? SourcedText.own("<p data-if=open>{{price}}</p>", name) : null);
        assertEquals(Map.of("gold", Set.of()), new KnownPage("pages:my", false, "").needs());
        assertEquals(List.of("open", "price"), List.copyOf(new KnownPage("mymod:shop", false, "").needs().keySet()));
        assertEquals(Map.of(), new KnownPage("mymod:gone", false, "").needs(), "無くなったページ");
    }
}
