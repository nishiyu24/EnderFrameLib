package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/** 第三者の MOD のコードを、配布 JAR と、公開する POM が名指す依存だけで組む。 */
public final class ThirdPartyCompiler {
    /** 配布 JAR。 */
    final Path modJar;
    /** 公開する POM。 */
    final String pom;
    /** 座標 → 内包の入力の JAR。 */
    private final Map<String, Path> inputs = new TreeMap<>();

    public ThirdPartyCompiler() throws IOException {
        String jar = System.getProperty("modjar.path"), in = System.getProperty("modjar.inputs"), pomPath = System.getProperty("modpom.path");
        assertNotNull(jar, "modjar.path が無い（build.gradle の test が渡す）");
        assertNotNull(pomPath, "modpom.path が無い");
        modJar = Path.of(jar);
        pom = Files.readString(Path.of(pomPath));
        for (String item : in.split("\\|")) {
            int eq = item.indexOf('=');
            inputs.put(item.substring(0, eq), Path.of(item.substring(eq + 1)));
        }
    }

    /** POM がコンパイルの範囲で名指すエンジンの成果物。 */
    List<Path> engineJars() {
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

    /** この MOD・エンジン・Minecraft・NeoForge。Minecraft からは、試験の JVM のクラスパスの JAR で足す（この MOD のクラスは JAR ではなくフォルダにある）。 */
    public List<Path> modClasspath() {
        List<Path> jars = engineJars();
        jars.add(modJar);
        for (String entry : System.getProperty("java.class.path").split(Pattern.quote(File.pathSeparator))) {
            Path path = Path.of(entry);
            String name = path.getFileName().toString();
            if (name.endsWith(".jar") && !name.startsWith("bulix-") && !path.equals(modJar)) jars.add(path);
        }
        return jars;
    }

    /** {@code sources}（{@code example/Shop.java} → 中身）を {@code folder} で組んだときの、エラー（ファイルと行つき）。 */
    public static List<String> errors(Path folder, Map<String, String> sources, List<Path> classpath) throws IOException {
        List<Path> written = new ArrayList<>();
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path file = folder.resolve("src").resolve(source.getKey());
            Files.createDirectories(file.getParent());
            written.add(Files.writeString(file, source.getValue()));
        }
        Path out = Files.createDirectories(folder.resolve("out"));
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = javac.getStandardFileManager(diagnostics, null, null)) {
            List<String> options = List.of("-proc:none", "-Xmaxerrs", "1000", "-d", out.toString(), "-classpath", String.join(File.pathSeparator, classpath.stream().map(Path::toString).toList()));
            javac.getTask(null, files, diagnostics, options, null, files.getJavaFileObjectsFromPaths(written)).call();
        }
        return diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                .map(d -> (d.getSource() == null ? "" : Path.of(d.getSource().toUri()).getFileName() + ":" + d.getLineNumber() + " ") + d.getMessage(null)).toList();
    }
}
