package com.nishiyu.enderframelib;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.module.ModuleDescriptor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 配布 JAR の形を検査する（M6f-7H-5）。エンジンは {@code META-INF/jarjar/} に JAR ごと内包し、クラスを展開しない。
 *
 * <p>見ること: 内包の一覧（{@code metadata.json}）と実際に入っている JAR が過不足なく一致し、版は求めた版で、範囲は正式の版なら
 * その版から次の長版の前まで、プレリリースの版ならその版だけ（M6f-7H-7B）。
 * 内包した JAR は解決した入力の JAR とバイト単位で同じ（SHA-256）で、明示のモジュールの名前を持ち、記述子の {@code provides} と
 * {@code META-INF/services} が一致する。根にエンジンの型・記述子・サービス登録、ゲームが持つライブラリ（LWJGL・Gson・SLF4J・JNA）、
 * 開発用のサンプルが無く、MOD の LICENSE と NOTICE がある。JEI は内包せず、連携は JEI の無い起動で読まれない（EF6-5）。ページの動画は JAR の中の資源か版を固定した URL を指す（{@link MediaReferences}。M6f-7H-7B）。
 * 根のテキストの項目（NUL を含まない UTF-8。{@code MANIFEST.MF} と画像・動画などのバイナリを除く）に CR が無い（M6f-7H-8。作業木の改行や
 * 組んだ OS に依らず、同じコミットから同じバイト列になる）。</p>
 */
final class ModJarInspector {
    static final String GROUP = "io.github.bulixengine";
    static final String JARJAR_DIR = "META-INF/jarjar/";
    static final String METADATA = JARJAR_DIR + "metadata.json";

    /** 版 {@code version} を内包するときの jarJar の範囲（{@code build.gradle} の bulixRange と同じ決まり）。 */
    static String range(String version) {
        if (version.contains("-")) return "[" + version + "]";
        return "[" + version + "," + (Integer.parseInt(version.split("[.-]")[0]) + 1) + ".0.0)";
    }

    /** 根に置いてはいけないもの（エンジンの展開・ゲームが持つライブラリの二重収録・開発用のサンプル）。 */
    private static final List<String> FORBIDDEN_ROOT_PREFIXES = List.of(
            "io/github/bulixengine/", "org/lwjgl/", "com/google/gson/", "org/slf4j/", "com/sun/jna/", "org/jetbrains/annotations/", "com/nishiyu/enderframelib/devtest/", "com/nishiyu/enderframelib/devtools/",
            "com/example/", "assets/tinyquarry/", "data/tinyquarry/", "data/quarry/");

    /**
     * その MOD がある起動でだけ読まれるパッケージ。相手の型はここだけが、ここの型はここだけが名指す（ほかが触ると、その MOD の無い起動で落ちる）。
     *
     * @param ours   こちらのパッケージ
     * @param theirs 相手の型のパッケージ
     * @param entry  相手が探して作る型
     */
    private record OtherMod(String name, List<String> ours, List<String> theirs, String entry) {}

    private static final String MOD = "com/nishiyu/enderframelib/";
    private static final List<OtherMod> OTHER_MODS = List.of(
            new OtherMod("JEI", List.of(MOD + "client/jei/", MOD + "loader/jei/"), List.of("mezz/jei/"), MOD + "client/jei/JeiIntegration"),
            new OtherMod("EMI", List.of(MOD + "client/emi/"), List.of("dev/emi/"), MOD + "client/emi/EmiIntegration"),
            new OtherMod("REI", List.of(MOD + "client/rei/"), List.of("me/shedaniel/", "dev/architectury/"), MOD + "client/rei/ReiIntegration"),
            new OtherMod("KubeJS", List.of(MOD + "kubejs/"), List.of("dev/latvian/mods/kubejs/"), MOD + "kubejs/EnderFrameKubePlugin"),
            new OtherMod("Rhino", List.of(MOD + "client/script/", MOD + "kubejs/"), List.of("dev/latvian/mods/rhino/"), MOD + "client/script/RhinoPages"));

    /** 配らない試験の物（src/gametest と src/devTest。EF13-11）。 */
    private static final Pattern TESTS = Pattern.compile("^com/nishiyu/enderframelib/gametest/|^data/[^/]+/structure/|^assets/enderframelib/media/|_test\\.html$");

    /** 本体が持たない物（EF13-11）: ブロックとアイテムの登録・資源、サンプルのページ、DevTools のコード。 */
    private static final Pattern TOOLS = Pattern.compile("devtools/|^assets/[^/]+/(?:blockstates|models|items|preview|enderframe_ui)/|^data/|/(?:LinuxDesktop|WebDevKit|InGameProfiler|FrameProfile)\\w*(?:\\$\\w+)*\\.class$");

    /** 組んだ版から上の NeoForge を全て受ける（EF7-1。同じ JAR が動くことは check.sh が最も新しい版で確かめる）。 */
    private static final Pattern NEWER_NEOFORGE = Pattern.compile("modId=\"neoforge\"\\s+type=\"required\"\\s+versionRange=\"\\[21\\.1\\.\\d+,\\)\"");

    private ModJarInspector() {
    }

    /**
     * @param modJar   完成した MOD の JAR
     * @param inputs   jarJar の構成が解決した JAR（{@code group:artifact:version} → ファイル）
     * @param version  内包すべきエンジンの版
     * @param expected 内包すべき成果物の名前（{@code bulix-core} など）
     * @return 見つけた欠陥（空なら合格）
     */
    static List<String> inspect(Path modJar, Map<String, Path> inputs, String version, Set<String> expected) throws IOException {
        List<String> problems = new ArrayList<>();
        Map<String, byte[]> entries = read(Files.readAllBytes(modJar));

        for (String name : entries.keySet()) {
            if (name.equals("module-info.class")) problems.add("根に module-info.class がある（エンジンの記述子を持ち込んだ）");
            for (String prefix : FORBIDDEN_ROOT_PREFIXES) {
                if (name.startsWith(prefix)) {
                    problems.add("根に " + prefix + " の項目がある: " + name);
                    break;
                }
            }
            for (OtherMod mod : OTHER_MODS) {
                if (mod.theirs.stream().anyMatch(name::startsWith)) problems.add("根に " + mod.name + " がある: " + name);
                if (!name.endsWith(".class") || mod.ours.stream().anyMatch(name::startsWith)) continue;
                String constants = new String(entries.get(name), StandardCharsets.ISO_8859_1); // 名指す型の名前は、定数の表に ASCII で入る
                if (Stream.concat(mod.ours.stream(), mod.theirs.stream()).anyMatch(constants::contains)) problems.add(mod.name + " の無い起動で読まれる型が " + mod.name + " の連携を名指す: " + name);
            }
            if (TESTS.matcher(name).find()) problems.add("試験の物がある: " + name);
            if (TOOLS.matcher(name).find()) problems.add("開発用の物がある: " + name);
            if (name.startsWith("META-INF/services/" + GROUP + ".")) problems.add("根にエンジンのサービス登録がある（結合した）: " + name);
            if (name.endsWith(".html")) {
                problems.addAll(MediaReferences.problems(name, new String(entries.get(name), StandardCharsets.UTF_8), entries::containsKey));
            }
            if (hasCarriageReturnInText(name, entries.get(name))) problems.add("テキストの項目の改行に CR がある: " + name);
        }
        for (OtherMod mod : OTHER_MODS) if (!entries.containsKey(mod.entry + ".class")) problems.add(mod.name + " との連携が無い: " + mod.entry);
        String plugins = new String(entries.getOrDefault("kubejs.plugins.txt", new byte[0]), StandardCharsets.UTF_8).strip();
        if (!entries.containsKey(plugins.replace('.', '/') + ".class")) problems.add("kubejs.plugins.txt の指す型が無い: " + plugins);
        String toml = new String(entries.getOrDefault("META-INF/neoforge.mods.toml", new byte[0]), StandardCharsets.UTF_8);
        for (String needed : List.of("displayURL=\"https://", "issueTrackerURL=\"https://")) {
            if (!toml.contains(needed)) problems.add("neoforge.mods.toml に " + needed + " が無い");
        }
        if (!NEWER_NEOFORGE.matcher(toml).find()) problems.add("neoforge.mods.toml が新しい NeoForge を断る");
        for (String required : List.of("META-INF/LICENSE", "META-INF/NOTICE", "META-INF/neoforge.mods.toml")) {
            if (!entries.containsKey(required)) problems.add("根に " + required + " が無い");
        }

        Map<String, String> expectedInputs = new TreeMap<>();
        for (String artifact : expected) expectedInputs.put(GROUP + ":" + artifact + ":" + version, artifact);
        if (!new TreeSet<>(inputs.keySet()).equals(expectedInputs.keySet())) {
            problems.add("jarJar の入力が " + expectedInputs.keySet() + " でない: " + new TreeSet<>(inputs.keySet()));
        }

        byte[] metadata = entries.get(METADATA);
        if (metadata == null) {
            problems.add(METADATA + " が無い");
            return problems;
        }
        Map<String, String> listed = new LinkedHashMap<>(); // 成果物 → 内包した道
        JsonArray jars = JsonParser.parseString(new String(metadata, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("jars");
        for (JsonElement e : jars) {
            JsonObject jar = e.getAsJsonObject();
            JsonObject id = jar.getAsJsonObject("identifier");
            JsonObject ver = jar.getAsJsonObject("version");
            String artifact = id.get("artifact").getAsString();
            String path = jar.get("path").getAsString();
            if (!GROUP.equals(id.get("group").getAsString())) problems.add("エンジン以外を内包している: " + id);
            if (!version.equals(ver.get("artifactVersion").getAsString())) {
                problems.add(artifact + " の内包した版が " + ver.get("artifactVersion").getAsString() + "（求めた版は " + version + "）");
            }
            String range = ver.get("range").getAsString();
            if (!range.equals(range(version))) problems.add(artifact + " の範囲 " + range + "（求めた範囲は " + range(version) + "）");
            if (jar.get("isObfuscated").getAsBoolean()) problems.add(artifact + " が難読化の印を持つ");
            if (listed.put(artifact, path) != null) problems.add(artifact + " を二度載せている");
        }
        if (!listed.keySet().equals(expected)) problems.add("内包の一覧が " + new TreeSet<>(expected) + " でない: " + new TreeSet<>(listed.keySet()));

        Set<String> nested = new TreeSet<>();
        for (String name : entries.keySet()) {
            if (name.startsWith(JARJAR_DIR) && name.endsWith(".jar")) nested.add(name);
        }
        if (!nested.equals(new TreeSet<>(listed.values()))) problems.add("内包した JAR " + nested + " が一覧 " + new TreeSet<>(listed.values()) + " と違う");

        for (Map.Entry<String, String> l : listed.entrySet()) {
            String artifact = l.getKey();
            byte[] bytes = entries.get(l.getValue());
            if (bytes == null) continue; // 上で数えた
            Path input = inputs.get(GROUP + ":" + artifact + ":" + version);
            if (input != null && !sha256(bytes).equals(sha256(Files.readAllBytes(input)))) {
                problems.add(artifact + " の内包した JAR が入力 " + input.getFileName() + " と違う（SHA-256）");
            }
            problems.addAll(checkModule(artifact, read(bytes)));
        }
        return problems;
    }

    /** 内包した 1 つの JAR: 明示のモジュールで、名前が成果物に合い、{@code provides} と {@code META-INF/services} が一致する。 */
    private static List<String> checkModule(String artifact, Map<String, byte[]> entries) throws IOException {
        List<String> problems = new ArrayList<>();
        byte[] info = entries.get("module-info.class");
        if (info == null) return List.of(artifact + " に module-info.class が無い（明示のモジュールでない）");
        ModuleDescriptor d = ModuleDescriptor.read(new ByteArrayInputStream(info));
        String want = GROUP + "." + artifact.substring("bulix-".length());
        if (!d.name().equals(want)) problems.add(artifact + " のモジュール名が " + d.name() + "（" + want + " であるべき）");
        Map<String, Set<String>> provides = new TreeMap<>();
        for (ModuleDescriptor.Provides p : d.provides()) provides.put(p.service(), new TreeSet<>(p.providers()));
        Map<String, Set<String>> services = new TreeMap<>();
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String name = e.getKey();
            if (!name.startsWith("META-INF/services/") || name.endsWith("/")) continue;
            Set<String> lines = new TreeSet<>();
            for (String line : new String(e.getValue(), StandardCharsets.UTF_8).split("\n")) {
                String t = line.replaceAll("#.*", "").trim();
                if (!t.isEmpty()) lines.add(t);
            }
            services.put(name.substring("META-INF/services/".length()), lines);
        }
        if (!provides.equals(services)) {
            problems.add(artifact + " の provides " + provides + " と META-INF/services " + services + " が違う");
        }
        return problems;
    }

    /** 改行を見ないバイナリの拡張子（内包した JAR は入力とのバイト一致で見る）。 */
    private static final Set<String> BINARY_EXTENSIONS = Set.of("class", "jar", "png", "jpg", "jpeg", "gif", "webp", "ico", "ogg", "mp4",
            "webm", "nbt", "ttf", "otf", "bin");

    /** 根のテキストの項目が CR を含むか（{@code MANIFEST.MF} は JAR の仕様の CRLF なので見ない）。 */
    static boolean hasCarriageReturnInText(String name, byte[] bytes) {
        if (name.equals("META-INF/MANIFEST.MF")) return false;
        int dot = name.lastIndexOf('.');
        if (dot > name.lastIndexOf('/') && BINARY_EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT))) return false;
        boolean cr = false;
        for (byte b : bytes) {
            if (b == 0) return false;
            if (b == '\r') cr = true;
        }
        if (!cr) return false;
        try {
            StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes));
            return true;
        } catch (java.nio.charset.CharacterCodingException e) {
            return false;
        }
    }

    static Map<String, byte[]> read(byte[] jar) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        try (InputStream in = new ByteArrayInputStream(jar); ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (!e.isDirectory()) out.put(e.getName(), zip.readAllBytes());
            }
        }
        return out;
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
