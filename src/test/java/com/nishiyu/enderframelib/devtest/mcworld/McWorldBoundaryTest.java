package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** 写しの世界（{@code devtest/mcworld}）を、いつでも別のリポジトリへ移せる形に保つ: 外への依存は決めた所だけ、外からの参照は無い。 */
class McWorldBoundaryTest {
    private static final String HERE = "com.nishiyu.enderframelib.devtest.mcworld", MOD = "com.nishiyu.enderframelib.";
    private static final Path ROOT = Path.of("src/devTest/java/com/nishiyu/enderframelib/devtest/mcworld"), ASSETS = Path.of("src/devTest/resources/assets/mcworld");
    /** 使ってよい外の型（Netty は、中の世界のパケットをバイトにする所と、その接続の開閉の状態だけ）。 */
    private static final List<String> ALLOWED = List.of("java.", "com.mojang.", "net.minecraft.", "net.neoforged.", "org.joml.", "org.lwjgl.", "org.slf4j.",
            "org.jetbrains.annotations.", "it.unimi.dsi.fastutil.", "io.netty.buffer.", "io.netty.channel.embedded.", "io.netty.handler.codec.DecoderException", "io.github.bulixengine.extension.", "io.github.bulixengine.host.", "io.github.bulixengine.web.");
    private static final Pattern IMPORT = Pattern.compile("^import (?:static )?([\\w.]+);", Pattern.MULTILINE);

    private static List<Path> sources(Path root) throws IOException {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    @Test
    void onlyTheScreenTouchesTheMod() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Path p : sources(ROOT)) {
            String text = Files.readString(p), name = p.getFileName().toString();
            Matcher m = IMPORT.matcher(text);
            while (m.find()) if (ALLOWED.stream().noneMatch(m.group(1)::startsWith) && !m.group(1).startsWith(HERE + ".") && !(name.equals("McWorldScreen.java") && m.group(1).startsWith(MOD + "client."))) wrong.add(name + ": " + m.group(1));
            String rest = IMPORT.matcher(text).replaceAll("").replace(HERE, "");
            if (rest.contains(MOD) || rest.contains("io.github.bulixengine.core") || rest.contains("io.github.bulixengine.common")) wrong.add(name + ": 完全な名前での参照");
        }
        assertEquals(List.of(), wrong);
    }

    @Test
    void nothingOutsideRefersToIt() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Path root : List.of(Path.of("src/main/java"), Path.of("src/devTest/java"), Path.of("src/test/java"))) {
            for (Path p : sources(root)) {
                if (!p.toString().replace('\\', '/').contains("/devtest/mcworld/") && Files.readString(p).contains("devtest.mcworld")) wrong.add(p.toString());
            }
        }
        assertEquals(List.of(), wrong);
    }

    /** Minecraft の絵・音・模型はリポジトリに入れない（実行時に、遊ぶ人の Minecraft から読む）。 */
    @Test
    void theAssetsAreOnlyThePage() throws IOException {
        try (Stream<Path> s = Files.walk(ASSETS)) {
            List<String> files = s.filter(Files::isRegularFile).map(p -> ASSETS.relativize(p).toString().replace('\\', '/')).toList();
            assertTrue(files.stream().allMatch(f -> f.endsWith(".html") || f.endsWith(".css")), files::toString);
        }
    }
}
