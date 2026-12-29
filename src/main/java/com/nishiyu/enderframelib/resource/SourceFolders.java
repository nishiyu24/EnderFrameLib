package com.nishiyu.enderframelib.resource;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.targets.CommonLaunchHandler;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 開発の起動で、MOD の頁と CSS を、ビルドが写した方（{@code build/resources/main}）でなく、作る人が書いている方（{@code src/main/resources}）から
 * 読む（EF6-1）。保存しただけで、見張りが気づく。配布の起動と、JAR の MOD・資源パックのファイルには効かない。
 */
public final class SourceFolders {
    /** {@code ResourcePackLoader} が MOD の資源に付ける名前の頭。後ろは、MOD の ID をカンマで並べたもの。 */
    private static final String MOD_PACK = "mod/";

    /** MOD の ID → 書いている方のフォルダー。 */
    private final Map<String, List<Path>> folders;

    private SourceFolders(Map<String, List<Path>> folders) {
        this.folders = folders;
    }

    public static SourceFolders ofThisLaunch() {
        return new SourceFolders(FMLEnvironment.production ? Map.of() : writtenFor(CommonLaunchHandler.getGroupedModFolders()));
    }

    /** {@code outputs}（MOD の ID → ビルドの出力）を、書いている方に替える。 */
    static SourceFolders of(Map<String, List<Path>> outputs) {
        return new SourceFolders(writtenFor(outputs));
    }

    private static Map<String, List<Path>> writtenFor(Map<String, List<Path>> outputs) {
        Map<String, List<Path>> found = new HashMap<>();
        outputs.forEach((mod, folders) -> found.put(mod,
                folders.stream().map(SourceFolders::writtenAt).filter(Objects::nonNull).filter(Files::isDirectory).toList()));
        return Map.copyOf(found);
    }

    /** ビルドの出力 {@code output} へ写す元。Gradle と IntelliJ の決まった並びでなければ null。 */
    static @Nullable Path writtenAt(Path output) {
        int last = output.getNameCount() - 1;
        Path project = last < 2 || output.getRoot() == null ? null : output.getParent().getParent().getParent();
        if (project == null) return null;
        String top = output.getName(last - 2).toString(), middle = output.getName(last - 1).toString(), name = output.getName(last).toString();
        String set;
        if (top.equals("build") && middle.equals("resources")) set = name; // Gradle: build/resources/<組>
        else if (top.equals("out") && name.equals("resources")) set = middle.equals("production") ? "main" : middle; // IntelliJ: out/production/resources
        else return null;
        return project.resolve("src").resolve(set).resolve("resources");
    }

    /** {@code type} の資源 {@code at} の本文。{@code found} は、資源パックの重なりから Minecraft が選んだもの。 */
    public String text(Resource found, PackType type, ResourceLocation at) throws IOException {
        Path written = written(found.sourcePackId(), type.getDirectory() + "/" + at.getNamespace() + "/" + at.getPath());
        try (InputStream in = written != null ? Files.newInputStream(written) : found.open()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private @Nullable Path written(String pack, String file) {
        if (folders.isEmpty() || !pack.startsWith(MOD_PACK)) return null;
        for (String mod : pack.substring(MOD_PACK.length()).split(",")) {
            for (Path folder : folders.getOrDefault(mod, List.of())) {
                Path at = folder.resolve(file);
                if (Files.isRegularFile(at)) return at;
            }
        }
        return null;
    }
}
