package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * 見本の頁の動画は MOD の資源か版を固定した URL で指す（M6f-7H-7B。以前は {@code media_test.html} の 9 箇所と確認用のパックの
 * {@code video.html} が旧リポジトリの枝 {@code dev/core/…} に依り、分割や枝の作り直しで消えた）。配布 JAR の側は
 * {@link ModJarPackagingTest} が同じ検査（{@link MediaReferences}）を掛ける。確認用のパックは MOD の外（リポジトリの
 * {@code scripts/mod-manual}）にあり、MOD の試験はチェックアウトの外を読まないので、M6a-5B で MOD の側へ移すまでは見ない
 * （パックの {@code video.html} も同梱の試料を指すように直した）。
 */
class MediaSamplesTest {
    private static final Path MAIN = Path.of("src/main/resources");
    private static final Path DEV = Path.of("src/devTest/resources");

    private static List<String> problemsUnder(Path root, Predicate<String> exists) throws IOException {
        List<String> problems = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".html")).sorted().toList()) {
                problems.addAll(MediaReferences.problems(root.relativize(p).toString(), Files.readString(p, StandardCharsets.UTF_8), exists));
            }
        }
        return problems;
    }

    private static boolean inMod(String asset) {
        return Files.isRegularFile(MAIN.resolve(asset)) || Files.isRegularFile(DEV.resolve(asset));
    }

    @Test
    void theModPagesUseBundledSamplesOrPinnedUrls() throws IOException {
        assertEquals(List.of(), problemsUnder(MAIN, MediaSamplesTest::inMod));
        assertEquals(List.of(), problemsUnder(DEV, MediaSamplesTest::inMod));
    }

    @Test
    void theBundledSamplesAreTheThreeContainers() {
        for (String name : List.of("h264_aac.mp4", "vp9_opus.webm", "vp8_vorbis.webm")) {
            assertTrue(Files.isRegularFile(MAIN.resolve("assets/enderframelib/media/" + name)), name);
        }
    }

    @Test
    void theCheckCatchesABranchUrlAndAMissingSample() {
        String page = """
                <video src="https://raw.githubusercontent.com/o/r/dev/media/h264_aac.mp4"></video>
                <video src='enderframelib:media/missing.mp4' loop></video>
                <video src="https://raw.githubusercontent.com/o/r/4ef36192ea5ab4a5a2b24a2f700d946e4acaa0a0/a.mp4"></video>
                <video src="enderframelib:media/h264_aac.mp4"></video>
                <img src="item:minecraft:bow">
                """;
        List<String> problems = MediaReferences.problems("page.html", page, MediaSamplesTest::inMod);
        assertEquals(2, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("参照 dev"), problems.get(0));
        assertTrue(problems.get(1).contains("missing.mp4"), problems.get(1));
        assertFalse(problems.toString().contains("4ef36192"), "コミットで固定した URL は通す");
    }
}
