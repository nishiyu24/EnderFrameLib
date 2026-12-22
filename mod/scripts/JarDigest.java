import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 配布 JAR と、その {@code META-INF/jarjar/} に内包した JAR の「名前・大きさ・SHA-256」を並べる（内包した JAR の値は
 * {@code engine.lock.tsv} の行と同じになる）。使い方: {@code java scripts/JarDigest.java <JAR>...}
 */
public class JarDigest {
    public static void main(String[] args) throws Exception {
        for (String a : args) {
            Path jar = Path.of(a);
            print(jar.getFileName().toString(), Files.readAllBytes(jar));
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                List<? extends ZipEntry> inner = zip.stream()
                        .filter(e -> e.getName().startsWith("META-INF/jarjar/") && e.getName().endsWith(".jar")).toList();
                for (ZipEntry e : inner) {
                    try (InputStream in = zip.getInputStream(e)) {
                        print("jarjar/" + e.getName().substring("META-INF/jarjar/".length()), in.readAllBytes());
                    }
                }
            }
        }
    }

    private static void print(String name, byte[] bytes) throws Exception {
        byte[] sha = MessageDigest.getInstance("SHA-256").digest(bytes);
        System.out.println(name + "\t" + bytes.length + "\t" + HexFormat.of().formatHex(sha));
    }
}
