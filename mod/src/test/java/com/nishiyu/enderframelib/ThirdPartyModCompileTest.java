package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 第三者の MOD は、この MOD を公開の依存として引くだけで、API が返すエンジンの型（{@code Document} ほか）を使える（M6f-7H-7B）。
 * 公開する POM が名指すエンジンの成果物と配布 JAR だけをクラスパスに置いて、第三者の MOD の典型のコードをコンパイルする。
 */
class ThirdPartyModCompileTest {
    private static final String CONSUMER = """
            package example.thirdparty;

            import com.nishiyu.enderframelib.api.ClientSession;
            import io.github.bulixengine.web.Document;
            import io.github.bulixengine.web.Element;

            public final class UsesTheDocument {
                public static void greet(ClientSession hud) {
                    hud.post(() -> {
                        Document d = hud.document();
                        Element p = d.createElement("p");
                        p.setTextContent("hello");
                        d.getBody().appendChild(p);
                    });
                }
            }
            """;

    private static Path modJar;
    private static String pom;
    private static Map<String, Path> inputs;

    @TempDir
    Path tmp;

    @BeforeAll
    static void readTheBuild() throws IOException {
        String jar = System.getProperty("modjar.path"), in = System.getProperty("modjar.inputs"), pomPath = System.getProperty("modpom.path");
        assertNotNull(jar, "modjar.path が無い（build.gradle の test が渡す）");
        assertNotNull(pomPath, "modpom.path が無い");
        modJar = Path.of(jar);
        pom = Files.readString(Path.of(pomPath));
        inputs = new TreeMap<>();
        for (String item : in.split("\\|")) {
            int eq = item.indexOf('=');
            inputs.put(item.substring(0, eq), Path.of(item.substring(eq + 1)));
        }
    }

    /** POM がコンパイルの範囲で名指すエンジンの成果物（座標 → 内包の入力の JAR）。 */
    private static List<Path> engineJarsThePomNames() {
        List<Path> jars = new ArrayList<>();
        Matcher m = Pattern.compile("<dependency>\\s*<groupId>io\\.github\\.bulixengine</groupId>\\s*<artifactId>([^<]+)</artifactId>\\s*"
                + "<version>([^<]+)</version>\\s*<scope>compile</scope>").matcher(pom);
        while (m.find()) {
            Path jar = inputs.get("io.github.bulixengine:" + m.group(1) + ":" + m.group(2));
            assertNotNull(jar, "POM の " + m.group(1) + ":" + m.group(2) + " が内包した版と違う: " + inputs.keySet());
            jars.add(jar);
        }
        return jars;
    }

    private List<String> compile(List<Path> classpath) throws IOException {
        Path src = tmp.resolve("src/example/thirdparty/UsesTheDocument.java");
        Files.createDirectories(src.getParent());
        Files.writeString(src, CONSUMER);
        Path out = Files.createDirectories(tmp.resolve("out"));
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = javac.getStandardFileManager(diagnostics, null, null)) {
            List<String> options = List.of("-proc:none", "-d", out.toString(), "-classpath",
                    String.join(java.io.File.pathSeparator, classpath.stream().map(Path::toString).toList()));
            javac.getTask(null, files, diagnostics, options, null, files.getJavaFileObjects(src)).call();
        }
        List<String> errors = new ArrayList<>();
        diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == javax.tools.Diagnostic.Kind.ERROR)
                .forEach(d -> errors.add(d.getMessage(null)));
        return errors;
    }

    @Test
    void thePublishedDependenciesAreEnoughToUseTheDocument() throws IOException {
        List<Path> engine = engineJarsThePomNames();
        assertEquals(3, engine.size(), "POM がコンパイルの範囲で 3 成果物を名指す: " + pom);
        List<Path> classpath = new ArrayList<>(engine);
        classpath.add(modJar);
        assertEquals(List.of(), compile(classpath));
    }

    @Test
    void withoutThePublishedDependenciesTheDocumentIsMissing() throws IOException {
        // 配布 JAR はエンジンを内包するが、根にクラスを展開しない: コンパイルの型は公開の依存から来る
        List<String> errors = compile(List.of(modJar));
        assertFalse(errors.isEmpty(), "エンジンの型が配布 JAR の根から見えた");
        assertTrue(errors.stream().anyMatch(e -> e.contains("io.github.bulixengine.web")), errors.toString());
    }
}
