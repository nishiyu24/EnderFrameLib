package com.nishiyu.enderframelib;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * 内包したエンジンの 3 成果物（bulix-core・bulix-gl・bulix-lwjgl）が同じ版で読み込まれたかを起動時に照合する（M6f-7H-7B）。
 *
 * <p>公式の装置は core と同じ版とだけ組む約束（PUBLIC_API_DESIGN の M6f-1）。NeoForge の jarJar は成果物ごとに別々に版を選ぶ
 * （範囲の重なりに入る版。最も高い版ではない）ので、別の MOD が新しい core だけを内包すると、core は新しい版・gl と lwjgl は
 * この MOD の版という組み合わせが読み込まれる。そのまま動かすと版の違う型の間で深いところで壊れるので、MOD を作る最初に止めて、
 * 理由を NeoForge の読み込みの失敗の画面に出す。プレリリースの版は jarJar の範囲をその版だけに固めるので、違う版を持つ MOD とは
 * NeoForge の版選びが止める（{@code build.gradle}）。</p>
 *
 * <p>版はエンジンの JAR のモジュールの記述子から読む（2.0.0-rc.4 から。rc.3 までの JAR は版を持たず、そのときは照合しない）。
 * 試験と開発の起動ではエンジンがクラスパス（名前の無いモジュール）にあり、照合しない。</p>
 */
public final class EngineVersions {
    /** 照合するモジュール（JPMS の名前 → 成果物の名前）。 */
    static final Map<String, String> MODULES = Map.of(
            "io.github.bulixengine.core", "bulix-core",
            "io.github.bulixengine.gl", "bulix-gl",
            "io.github.bulixengine.lwjgl", "bulix-lwjgl");

    private EngineVersions() {}

    /**
     * 読み込まれたエンジンの版の食い違い（空なら同じ版、または照合の手がかりが無い）。
     *
     * @param loaded 成果物の名前 → 記述子の版（記述子が版を持たなければ空）。見つからない成果物は載せない
     */
    static List<String> problems(Map<String, Optional<String>> loaded) {
        List<String> problems = new ArrayList<>();
        if (loaded.isEmpty()) return problems; // クラスパスで動いている（試験・開発の起動）
        for (String artifact : new TreeSet<>(MODULES.values())) {
            if (!loaded.containsKey(artifact)) problems.add(artifact + " is not loaded");
        }
        TreeSet<String> versions = new TreeSet<>();
        boolean anyUnknown = false;
        for (Optional<String> v : loaded.values()) {
            if (v.isPresent()) versions.add(v.get());
            else anyUnknown = true;
        }
        if (versions.size() > 1 || (!versions.isEmpty() && anyUnknown)) {
            problems.add("the loaded Bulix engine artifacts have different versions: " + describe(loaded));
        }
        return problems;
    }

    /** 読み込まれたエンジンの版（エンジンが名前の無いモジュールにあれば空）。 */
    static Map<String, Optional<String>> loaded() {
        Module core = io.github.bulixengine.host.BulixEngine.class.getModule();
        Map<String, Optional<String>> found = new LinkedHashMap<>();
        if (!core.isNamed() || core.getLayer() == null) return found;
        for (var e : MODULES.entrySet()) {
            core.getLayer().findModule(e.getKey()).ifPresent(m -> found.put(e.getValue(), m.getDescriptor().rawVersion()));
        }
        return found;
    }

    /**
     * 読み込まれたエンジンの 3 成果物が同じ版かを照合し、違えば止める（MOD を作る最初に呼ぶ）。
     *
     * @throws IllegalStateException 版が混ざっている（別の MOD が違う版のエンジンの一部を内包している）
     */
    public static void check() {
        Map<String, Optional<String>> loaded = loaded();
        List<String> problems = problems(loaded);
        if (!problems.isEmpty()) {
            throw new IllegalStateException("EnderFrameLib needs bulix-core, bulix-gl and bulix-lwjgl of one version: "
                    + String.join("; ", problems) + ". Another mod bundles a different Bulix version (or only some of its artifacts);"
                    + " use mod versions that bundle the same Bulix version.");
        }
        if (!loaded.isEmpty()) EnderFrameLib.LOGGER.info("Bulix engine loaded: {}", describe(loaded));
    }

    private static String describe(Map<String, Optional<String>> loaded) {
        StringBuilder sb = new StringBuilder();
        for (String artifact : new TreeSet<>(loaded.keySet())) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(artifact).append(' ').append(loaded.get(artifact).orElse("(no version)"));
        }
        return sb.toString();
    }
}
