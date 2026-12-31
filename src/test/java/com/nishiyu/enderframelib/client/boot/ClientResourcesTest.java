package com.nishiyu.enderframelib.client.boot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.SourceFolders;
import com.nishiyu.enderframelib.resource.SourcedText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.flag.FeatureFlagSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ページのファイルの出どころは、名前でなく、Minecraft が選んだパックで決まる（EF10-4）。 */
class ClientResourcesTest {
    @TempDir Path folder;

    private PackResources pack(String id, PackSource source, String text) throws IOException {
        Path file = folder.resolve(id).resolve("assets/mymod/ui/map.html");
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        return new PathPackResources(new PackLocationInfo(id, Component.literal(id), source, Optional.empty()), folder.resolve(id));
    }

    private static SourcedText read(PackResources... packs) {
        try (MultiPackResourceManager files = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, List.of(packs))) {
            return ClientResources.read(files, SourceFolders.ofThisLaunch(), "mymod:ui/map.html");
        }
    }

    @Test
    @DisplayName("手元のパックのファイルは手元、サーバーかワールドか知らない所のパックのファイルはサーバー")
    void thePackDecides() throws IOException {
        for (PackSource own : List.of(PackSource.DEFAULT, PackSource.BUILT_IN, PackSource.FEATURE)) {
            assertEquals(new SourcedText("own", PageOrigin.OWN, "mymod:ui/map.html"), read(pack("own", own, "own")));
        }
        for (PackSource other : List.of(PackSource.SERVER, PackSource.WORLD, PackSource.create(UnaryOperator.identity(), true))) {
            assertEquals(new SourcedText("other", PageOrigin.SERVER, "mymod:ui/map.html"), read(pack("other", other, "other")));
        }
    }

    @Test
    @DisplayName("MOD のパックは、NeoForge が別のパックの子にして印を付け替えても、手元")
    void aPackOfAModIsOwn() throws IOException {
        PackResources files = pack("mod/mymod", PackSource.DEFAULT, "own");
        Pack.ResourcesSupplier supplier = new PathPackResources.PathResourcesSupplier(folder.resolve("mod/mymod"));
        PackSelectionConfig hidden = new PackSelectionConfig(false, Pack.Position.TOP, false);
        Pack.Metadata meta = new Pack.Metadata(Component.empty(), PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of(), true);
        Pack mod = new Pack(files.location(), supplier, meta, hidden);
        Pack all = new Pack(new PackLocationInfo("mod_resources", Component.empty(), PackSource.DEFAULT, Optional.empty()), supplier, meta, hidden).withChildren(List.of(mod));
        PackResources opened = all.getChildren().getFirst().open();
        assertNotEquals(PackSource.DEFAULT, opened.location().source());
        assertEquals(PageOrigin.OWN, read(opened).origin());
    }

    @Test
    @DisplayName("同じ名前のファイルが重なれば、上のパックの本文と出どころになる")
    void thePackOnTopWins() throws IOException {
        PackResources own = pack("own", PackSource.DEFAULT, "own"), server = pack("server", PackSource.SERVER, "server");
        assertEquals(new SourcedText("server", PageOrigin.SERVER, "mymod:ui/map.html"), read(own, server));
        assertEquals(new SourcedText("own", PageOrigin.OWN, "mymod:ui/map.html"), read(server, own));
    }

    @Test
    @DisplayName("パックに無ければ、JAR のファイルを手元として読む")
    void theJarIsOwn() {
        try (MultiPackResourceManager none = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, List.of())) {
            assertEquals(PageOrigin.OWN, ClientResources.read(none, SourceFolders.ofThisLaunch(), "enderframelib:enderframe_ui/state_test.html").origin());
            assertEquals(SourcedText.NONE, ClientResources.read(none, SourceFolders.ofThisLaunch(), "enderframelib:enderframe_ui/none.html"));
        }
    }
}
