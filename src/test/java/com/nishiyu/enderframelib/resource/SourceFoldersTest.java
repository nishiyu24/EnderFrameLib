package com.nishiyu.enderframelib.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.Resource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 開発の起動では、ビルドがコピーした方でなく、書いている方から読む（EF6-1）。 */
class SourceFoldersTest {
    @TempDir Path project;

    /** Minecraft が資源パック {@code pack} から選んだファイル。 */
    private static Resource built(String pack) {
        var from = new PathPackResources(new PackLocationInfo(pack, Component.empty(), PackSource.DEFAULT, Optional.empty()), Path.of("."));
        return new Resource(from, () -> new ByteArrayInputStream("built".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("ビルドの出力から、コピーする元を引く。決まった並びでなければ引かない")
    void theSourceIsNextToTheOutput() {
        Path src = project.resolve("src");
        assertEquals(src.resolve("main/resources"), SourceFolders.writtenAt(project.resolve("build/resources/main")));
        assertEquals(src.resolve("devTest/resources"), SourceFolders.writtenAt(project.resolve("build/resources/devTest")));
        assertEquals(src.resolve("main/resources"), SourceFolders.writtenAt(project.resolve("out/production/resources")));
        assertNull(SourceFolders.writtenAt(project.resolve("build/classes/java/main")));
        assertNull(SourceFolders.writtenAt(Path.of("main")));
        assertNull(SourceFolders.writtenAt(project.getRoot()));
    }

    @Test
    @DisplayName("自分の MOD のファイルだけを書いている方から読む。資源パックとほかの MOD が替えたファイルは、そのまま")
    void onlyFilesOfTheModComeFromItsSource() throws IOException {
        Path html = project.resolve("src/main/resources/assets/mymod/ui/map.html");
        Files.createDirectories(html.getParent());
        Files.writeString(html, "書いている方");
        SourceFolders folders = SourceFolders.of(Map.of("mymod", List.of(project.resolve("build/classes/java/main"), project.resolve("build/resources/main"))));
        ResourceLocation map = ResourceLocation.parse("mymod:ui/map.html");
        assertEquals("書いている方", folders.text(built("mod/mymod"), PackType.CLIENT_RESOURCES, map));
        assertEquals("書いている方", folders.text(built("mod/other,mymod"), PackType.CLIENT_RESOURCES, map), "1 つのファイルに 2 つの MOD");
        for (String pack : List.of("mod/other", "file/mymod", "zip/mymod", "my")) assertEquals("built", folders.text(built(pack), PackType.CLIENT_RESOURCES, map), pack);
        assertEquals("built", folders.text(built("mod/mymod"), PackType.SERVER_DATA, map), "data の方には無い");
        assertEquals("built", SourceFolders.of(Map.of()).text(built("mod/mymod"), PackType.CLIENT_RESOURCES, map));
    }
}
