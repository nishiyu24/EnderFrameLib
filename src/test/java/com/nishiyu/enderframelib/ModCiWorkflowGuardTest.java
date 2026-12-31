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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * CI のジョブは、決めたリポジトリで開発者本人が起こした実行だけに限る（M6a-5B）。条件の合わないジョブは失敗でなく skip になるので、
 * 条件の書き誤りは「何も検査していないのに落ちない」形で現れる。以前の条件は所有者の名前と比べていて、組織が持つリポジトリでは
 * 全てのジョブが飛ばされた。
 */
class ModCiWorkflowGuardTest {
    private static final Path WORKFLOWS = Path.of(".github/workflows");
    private static final Pattern JOB = Pattern.compile("(?m)^  ([\\w-]+):[ \\t]*$");
    private static final Pattern USES = Pattern.compile("(?m)^\\s*(?:- )?uses:\\s*(\\S+)");

    static List<String> problems(String name, String yaml) {
        List<String> bad = new ArrayList<>();
        String text = yaml.replace("\r\n", "\n").replaceAll("(?m)^\\s*#.*$", "");
        int jobs = text.indexOf("\njobs:\n");
        if (jobs < 0) return List.of(name + ": jobs が無い");
        String body = text.substring(jobs + 7);
        Matcher m = JOB.matcher(body);
        List<Integer> starts = new ArrayList<>();
        List<String> names = new ArrayList<>();
        while (m.find()) {
            starts.add(m.start());
            names.add(m.group(1));
        }
        if (starts.isEmpty()) bad.add(name + ": ジョブが無い");
        for (int i = 0; i < starts.size(); i++) {
            String job = body.substring(starts.get(i), i + 1 < starts.size() ? starts.get(i + 1) : body.length());
            String at = name + "#" + names.get(i);
            int steps = job.indexOf("\n    steps:");
            String head = steps < 0 ? job : job.substring(0, steps);
            if (!head.contains("github.actor_id == '183931123'")) bad.add(at + ": 実行者を限っていない");
            if (!head.contains("github.repository_id == '")) bad.add(at + ": リポジトリを限っていない");
            if (head.contains("repository_owner")) bad.add(at + ": 所有者の名前と比べている（組織のリポジトリで全て飛ばされる）");
            if (!names.get(i).equals("repository") && !head.contains("github.triggering_actor == github.actor")) bad.add(at + ": 再実行した人を限っていない");
        }
        Matcher u = USES.matcher(text);
        while (u.find()) {
            if (!u.group(1).matches("[\\w./-]+@[0-9a-f]{40}")) bad.add(name + ": 固定していないアクション " + u.group(1));
        }
        return bad;
    }

    @Test
    void everyJobIsLimitedToTheKnownRepositoriesAndActor() throws IOException {
        List<String> bad = new ArrayList<>();
        List<Path> files;
        try (Stream<Path> s = Files.list(WORKFLOWS)) {
            files = s.filter(p -> p.toString().endsWith(".yml")).sorted().toList();
        }
        assertTrue(files.size() >= 2, "ワークフローが見つからない: " + files);
        for (Path f : files) bad.addAll(problems(f.getFileName().toString(), Files.readString(f, StandardCharsets.UTF_8)));
        assertEquals(List.of(), bad);
        assertTrue(Files.readString(WORKFLOWS.resolve("build.yml"), StandardCharsets.UTF_8).contains("\n  repository:"),
                "知らないリポジトリで全ジョブが飛ばされたことを知らせるジョブが build.yml にある");
    }

    @Test
    void guardCatchesEachForm() {
        String ok = "on: push\njobs:\n  a:\n    if: github.repository_id == '1' && github.actor_id == '183931123' && github.triggering_actor == github.actor\n"
                + "    steps:\n      - uses: actions/checkout@" + "0".repeat(40) + "\n";
        assertEquals(List.of(), problems("ok", ok));
        assertFalse(problems("owner", ok.replace("== github.actor\n", "== github.repository_owner\n")).isEmpty());
        assertFalse(problems("open", ok.replaceAll("(?m)^    if:.*\n", "")).isEmpty());
        assertFalse(problems("tag", ok.replace("0".repeat(40), "v6")).isEmpty());
        assertFalse(problems("second", ok + "  b:\n    steps:\n      - run: x\n").isEmpty());
    }

    /** 指定なしの起動・IDE と CI が同じエンジンを使う: 既定の版と、照合する版は 1 つ（M6a-5C）。 */
    @Test
    void theDefaultEngineIsTheLockedOne() throws IOException {
        Matcher lock = Pattern.compile("(?m)^# version\\t(\\S+)").matcher(Files.readString(Path.of("engine.lock.tsv"), StandardCharsets.UTF_8));
        Matcher property = Pattern.compile("(?m)^bulix_version=(\\S+)").matcher(Files.readString(Path.of("gradle.properties"), StandardCharsets.UTF_8));
        assertTrue(lock.find() && property.find(), "版が書いてある");
        assertEquals(lock.group(1), property.group(1), "gradle.properties の bulix_version と engine.lock.tsv の版");
    }

    /** EF7-3: CI の版ごとのジョブは、固定したエンジンで組める全ての版を、check.sh で流す。 */
    @Test
    void everyMinecraftVersionHasItsJob() throws IOException {
        String properties = Files.readString(Path.of("gradle.properties"), StandardCharsets.UTF_8);
        List<String> wanted = new ArrayList<>(List.of(value(properties, "minecraft_version")));
        try (Stream<Path> s = Files.list(Path.of("src/mc"))) {
            for (Path file : s.filter(p -> p.toString().endsWith(".properties")).sorted().toList()) {
                String needs = value(Files.readString(file, StandardCharsets.UTF_8), "engine");
                if (needs == null || needs.equals(value(properties, "bulix_version"))) wanted.add(file.getFileName().toString().replace(".properties", ""));
            }
        }
        String build = Files.readString(WORKFLOWS.resolve("build.yml"), StandardCharsets.UTF_8);
        Matcher matrix = Pattern.compile("(?m)^        mc: \\[(.+?)\\]").matcher(build);
        assertTrue(matrix.find(), "版の一覧がある");
        assertEquals(wanted, Stream.of(matrix.group(1).split(",")).map(v -> v.strip().replace("'", "")).toList());
        assertTrue(build.lines().anyMatch(l -> l.strip().equals("run: bash scripts/check.sh --mc ${{ matrix.mc }}")), "CI は、版ごとに check.sh の全部を流す");
    }

    /** EF11-4: サンプルの MOD は、いま組んだ MOD を引いて毎回組み、その試験を回す。 */
    @Test
    void theExampleModIsBuiltOnEveryCheck() throws IOException {
        String check = Files.readString(Path.of("scripts/check.sh"), StandardCharsets.UTF_8);
        assertTrue(check.contains("cd examples/tiny-quarry") && check.contains("build runGameTestServer") && check.lines().anyMatch(l -> l.strip().equals("example")), "check.sh がサンプルを組む");
    }

    /** EF13-7: 配布 JAR は、本体だけ（プレイヤー）と、DevTools の JAR を足した形の両方で、全ての版で動かす。 */
    @Test
    void theJarIsCheckedWithAndWithoutTheTools() throws IOException {
        String check = Files.readString(Path.of("scripts/check.sh"), StandardCharsets.UTF_8);
        assertTrue(check.contains("tasks=(build runGameTestServer runPackagedGameTestServer)"), "1.21.1 の本体だけ");
        assertTrue(check.lines().anyMatch(l -> l.strip().equals("run -PefDevtools runPackagedGameTestServer")), "1.21.1 の 2 つの JAR");
        assertTrue(check.contains("run -Pmc=\"$mc\" assemble runGameTestServer runPackagedGameTestServer") && check.contains("run -Pmc=\"$mc\" -PefDevtools runPackagedGameTestServer"), "ほかの版");
    }

    private static String value(String properties, String key) {
        Matcher m = Pattern.compile("(?m)^" + key + "=(\\S+)").matcher(properties);
        return m.find() ? m.group(1) : null;
    }

    /** EF7-1: 組む版より新しい NeoForge を検査が必ず通り、文書はその 2 つの版を言う。 */
    @Test
    void theJarIsCheckedOnTheNewestNeoForge() throws IOException {
        String properties = Files.readString(Path.of("gradle.properties"), StandardCharsets.UTF_8);
        Matcher built = Pattern.compile("(?m)^neo_version=21\\.1\\.(\\d+)\\s*$").matcher(properties);
        Matcher newest = Pattern.compile("(?m)^neo_newest_version=21\\.1\\.(\\d+)\\s*$").matcher(properties);
        assertTrue(built.find() && newest.find(), "Minecraft 1.21.1 の NeoForge の版が 2 つ書いてある");
        assertTrue(Integer.parseInt(newest.group(1)) > Integer.parseInt(built.group(1)), "確かめる版は、組む版より新しい");
        String check = Files.readString(Path.of("scripts/check.sh"), StandardCharsets.UTF_8);
        assertTrue(check.contains("run -PefNeo=\"$newest\" runPackagedGameTestServer"), "check.sh が新しい版で配布 JAR を動かす");
        String guide = Files.readString(Path.of("docs/getting-started.html"), StandardCharsets.UTF_8);
        assertTrue(guide.contains("NeoForge 21.1." + built.group(1) + " or newer (tested up to 21.1." + newest.group(1) + ")"), "ガイドの版が gradle.properties と同じ");
    }
}
