package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.core.DocLinks;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** MOD の文書（{@code mod/} 直下と {@code mod/docs/}）の相対リンクが実在する（:core の DocConsistencyTest と同じ規則。M6a-2）。 */
class ModDocLinksTest {
    private static final Path ROOT = Path.of("").toAbsolutePath();

    @Test
    void relativeLinksInModDocsResolve() throws IOException {
        List<Path> docs = new ArrayList<>();
        try (Stream<Path> s = Files.list(ROOT.resolve("mod"))) {
            s.filter(p -> p.getFileName().toString().endsWith(".md")).sorted().forEach(docs::add);
        }
        try (Stream<Path> s = Files.walk(ROOT.resolve("mod/docs"))) {
            s.filter(p -> p.getFileName().toString().endsWith(".md")).sorted().forEach(docs::add);
        }
        assertTrue(docs.size() >= 5, "MOD の文書が少なすぎる（作業ディレクトリはリポジトリ直下か）: " + docs);
        List<String> bad = new ArrayList<>();
        for (Path doc : docs) bad.addAll(DocLinks.broken(ROOT, doc, Files.readString(doc, StandardCharsets.UTF_8)));
        assertTrue(bad.isEmpty(), "MOD の文書のリンク切れ:\n  " + String.join("\n  ", bad));
    }
}
