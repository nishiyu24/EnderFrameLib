package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** MOD の文書（直下と {@code docs/}）の相対リンクが MOD のディレクトリの中に実在する（M6a-2。外へは URL で張る。M6f-7H-5）。 */
class ModDocLinksTest {
    private static final Path ROOT = Path.of("").toAbsolutePath();

    @Test
    void relativeLinksInModDocsResolve() throws IOException {
        List<Path> docs = new ArrayList<>();
        try (Stream<Path> s = Files.list(ROOT)) {
            s.filter(p -> p.toString().endsWith(".md")).sorted().forEach(docs::add);
        }
        try (Stream<Path> s = Files.walk(ROOT.resolve("docs"))) {
            s.filter(p -> p.toString().endsWith(".md") || p.toString().endsWith(".html")).sorted().forEach(docs::add);
        }
        assertTrue(docs.size() >= 5, "MOD の文書が少なすぎる（作業ディレクトリは MOD のディレクトリか）: " + docs);
        List<String> bad = new ArrayList<>();
        for (Path doc : docs) bad.addAll(ModDocLinks.broken(ROOT, doc, Files.readString(doc, StandardCharsets.UTF_8)));
        assertTrue(bad.isEmpty(), "MOD の文書のリンク切れ:\n  " + String.join("\n  ", bad));
    }

    @Test
    void htmlLinksStayInsideTheMod() {
        List<String> bad = ModDocLinks.broken(ROOT, ROOT.resolve("docs/getting-started.html"), """
                <link rel="stylesheet" href="reader.css" />
                <a href="headless-state.html#section-1">state</a>
                <a href="../../docs/COVERAGE.html">outside</a>
                <code>&lt;a href="example.html"&gt;</code>
                """);
        assertTrue(bad.size() == 1 && bad.getFirst().contains("../../docs/COVERAGE.html"), bad.toString());
    }
}
