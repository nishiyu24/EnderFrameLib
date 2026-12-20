package com.nishiyu.enderframelib.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import io.github.bulixengine.core.paint.*;
import io.github.bulixengine.core.text.*;
import io.github.bulixengine.core.text.model.*;

/**
 * MOD 側（client・server・network）の構造の番人。MOD のソースだけを数える（M6a-2・決定 DL: MOD の試験は :core のファイルを読まない）。
 * 同じ指標の :core の側（DOM の書き換え・表示リストの正規表現・フォーカス・バインディング・組み立て・入れ子型・CSS の分割・文書）は
 * :core の {@code StructurePlanRatchetTest} が持ち、:core の純度は {@code ArchitectureHealthTest#coreModuleBoundaryPurity} が見る。
 *
 * <p>MOD 時代の構造計画（STRUCTURE_PLAN.md。現存しない）の T0 で決めた管理指標（M1〜M8）を上限値として持つ。
 * メッセージの S1〜S11 はその計画の節、Phase 1 / T8 は {@code docs/plan/archive/00_refactoring_plan_mod_era.md} の番号。
 * ここに書いた数は「今の作業ツリーの実測値」で、フェーズを進めて数を減らしたら
 * 同じコミットで上限も下げる。増えた場合は CI で落ちる。</p>
 */
public class ArchitectureTest {

    private static final Path MAIN = Paths.get("mod/src/main/java/com/nishiyu/enderframelib");
    private static final Path TEST = Paths.get("mod/src/test/java/com/nishiyu/enderframelib");

    /** M1: セッション ID をキーにした static な状態を持つクラス（2026-10-20 時点: 1。ClientWebManager の登録簿のみ）。 */
    private static final int M1_MAX_SESSION_STATE_OWNERS = 1;
    /** M2: フォーカス状態の持ち場（MOD は持たない。:core の InteractionState だけ。:core の側は StructurePlanRatchetTest）。 */
    private static final int M2_MAX_FOCUS_STATE_OWNERS = 0;
    /** M3: ClientWebManager の public static メソッド（2026-10-20 時点: 8）。 */
    private static final int M3_MAX_CLIENT_WEB_MANAGER_PUBLIC_STATIC = 8;
    /** M4: テンプレート・バインディングを解釈するクラス（MOD の client は持たない。画面の状態は :core の View#state、MOD の宣言は MOD の dom パッケージ。M6f-7D）。 */
    private static final int M4_MAX_BINDING_INTERPRETERS = 0;
    /** M5: スタイル→ボックス→レイアウト→ディスプレイリストを組む場所（MOD は持たない。:core の V3Frame だけ）。 */
    private static final int M5_MAX_PIPELINE_BUILDERS = 0;
    /** M6: 入力をイベントに変える経路（2026-10-21 時点: 1。SessionInput のみ）。 */
    private static final int M6_MAX_INPUT_ENTRY_POINTS = 1;
    /** M7: 2 つ以上のパッケージから参照される入れ子型（api は公開面のまとまりとして除外）。 */
    private static final int M7_MAX_CROSS_PACKAGE_NESTED_TYPES = 0;

    /** M1 拡張: シングルトンの static フィールドに持つ画面・セッション単位のコールバック（Phase 1 / T8 で 0 にした。2026-10-25）。 */
    private static final int M1X_MAX_STATIC_CALLBACK_FIELDS = 0;
    /** M1 拡張: コマンド定義クラス内のサーバー状態コレクション（Phase 1 / T8 で server/HologramRegistry へ移し 0 にした。2026-10-25）。 */
    private static final int M1X_MAX_COMMAND_STATE_COLLECTIONS = 0;
    /** DOM 属性の直接書き換え（直列化の復元だけが構築の口で書く。Mc のタグ展開は公開 SPI の TagTemplate になり DOM を触らない。Phase 1 / T8 で 0 にした。2026-10-25）。 */
    private static final int DOM_MAX_DIRECT_ATTR_WRITES = 0;
    /** S4 の入力経路。ここが増えたら入力の直し漏れがまた起きる。 */
    private static final List<String> INPUT_ENTRY_POINTS = List.of(
            "client/SessionInput.java"
    );

    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");
    private static final Pattern CLEAR_SESSION = Pattern.compile("\\bstatic\\s+void\\s+clearSession(?:State)?\\s*\\(");
    private static final Pattern FOCUS_STATE_FIELD =
            Pattern.compile("\\b(?:String|Element|HtmlNode)\\s+(?:focusedElementBaseId|activeElement|focusedNode)\\b(?!\\s*\\()");
    private static final Pattern NESTED_TYPE = Pattern.compile(
            "(?m)^\\s+(?:@[\\w.]+\\s+)*(?:public|protected|private)?\\s*(?:static\\s+)?(?:final\\s+)?"
                    + "(?:abstract\\s+)?(?:sealed\\s+)?(?:non-sealed\\s+)?(?:class|interface|record|enum)\\s+"
                    + "([A-Za-z_$][\\w$]*)");
    /** M5 の組み立ての印: 箱の木 → 断片木の段を作る所（M2c-3 で経路を 1 本にしてからは {@code V3Frame} だけ）。 */
    private static final Pattern NEW_PIPELINE = Pattern.compile("\\bnew\\s+(?:io\\.github\\.bulixengine\\.core\\.layout\\.fragment\\.)?FragmentPipeline\\s*\\(");

    /**
     * client/ は server/ を参照しない（import でも完全修飾名でも）。両側で使う型は network/ か common/ に置く。
     *
     * 何が壊れていたか: Headless State の NBT 変換（StateNbtConverter）が server/state にあり、
     * クライアントのパケット処理が完全修飾名で server を参照していた。core の番人だけでは見えなかった。
     */
    @Test
    public void testClientDoesNotDependOnServer() throws IOException {
        Path client = MAIN.resolve("client");
        assertTrue(Files.isDirectory(client), "client パッケージが見つかりません: " + client.toAbsolutePath());

        List<String> violations = new ArrayList<>();
        for (Path path : javaFiles(client)) {
            if (Files.readString(path).contains("com.nishiyu.enderframelib.server.")) {
                violations.add(mainRelative(path));
            }
        }
        assertTrue(violations.isEmpty(),
                "【アーキテクチャ違反】 client/ が server/ に依存しています。両側で使う型は network/ か common/ へ移してください:\n  "
                        + String.join("\n  ", violations));
    }

    // ------------------------------------------------------------------
    // T0 のラチェット（M1〜M8）
    // ------------------------------------------------------------------

    @Test
    public void testM1SessionStateOwnersDoNotGrow() throws IOException {
        List<String> owners = new ArrayList<>();
        for (Path path : javaFiles(MAIN.resolve("client"))) {
            if (CLEAR_SESSION.matcher(Files.readString(path)).find()) {
                owners.add(relative(path));
            }
        }
        assertAtMost("M1 セッション状態の static な持ち主", M1_MAX_SESSION_STATE_OWNERS, owners,
                "セッションごとの状態は SessionContext のフィールドにしてください（STRUCTURE_PLAN S1）。");
    }

    @Test
    public void testM1xNoStaticCallbackFieldsInSingletons() throws IOException {
        Pattern field = Pattern.compile("(?m)^\\s*(?:private|public|protected)?\\s*static\\s+(?:volatile\\s+)?"
                + "(?!final\\b)\\w*Callback\\w*\\s+\\w+\\s*(?:=|;)");
        List<String> found = new ArrayList<>();
        for (Path path : javaFiles(MAIN.resolve("client"))) {
            Matcher matcher = field.matcher(Files.readString(path));
            while (matcher.find()) found.add(relative(path) + " → " + matcher.group().trim());
        }
        assertAtMost("M1拡張 static なコールバックフィールド", M1X_MAX_STATIC_CALLBACK_FIELDS, found,
                "画面・セッションごとのコールバックは SessionContext（または sessionId ごとの登録簿）に持たせてください（REFACTORING_PLAN Phase 1 / T8）。");
    }

    @Test
    public void testM1xCommandClassesHoldNoServerState() throws IOException {
        Pattern field = Pattern.compile("(?m)^\\s*(?:private|public|protected)?\\s*static\\s+(?:final\\s+)?"
                + "[\\w.]*(?:Map|Set|List|Queue|Deque)<[^;=]*>\\s+\\w+\\s*=\\s*new\\b");
        List<String> found = new ArrayList<>();
        for (Path path : javaFiles(MAIN.resolve("server"))) {
            if (!path.getFileName().toString().endsWith("Commands.java")) continue;
            Matcher matcher = field.matcher(Files.readString(path));
            while (matcher.find()) found.add(relative(path) + " → " + matcher.group().trim());
        }
        assertAtMost("M1拡張 コマンドクラス内のサーバー状態", M1X_MAX_COMMAND_STATE_COLLECTIONS, found,
                "サーバー状態は server/ の状態管理クラスに置き、コマンドクラスは呼び出すだけにしてください（REFACTORING_PLAN Phase 1 / T8）。");
    }

    @Test
    public void testDomAttributesAreNotWrittenDirectly() throws IOException {
        // 節の欄は core.dom.node の外から見えない（M5-4 ①）。知らせを出さない書き込みは構築の口 NodeBuild だけ（M5-3b で節のメソッドから出した）
        Pattern write = Pattern.compile("\\bNodeBuild\\.(?:putAttribute|deleteAttribute)\\(");
        List<String> found = new ArrayList<>();
        for (Path path : javaFiles(MAIN)) {
            String rel = mainRelative(path);
            if (rel.equals("network/HtmlNodeSerializer.java")) continue; // 受け取った木の復元（M6a-7 C1 で DomMutationRecord の写しを消した）
            String[] lines = Files.readString(path).split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (write.matcher(lines[i]).find()) found.add(rel + ":" + (i + 1));
            }
        }
        assertAtMost("DOM 属性の直接書き換え", DOM_MAX_DIRECT_ATTR_WRITES, found,
                "setAttribute / removeAttribute（MutationObserver と無効化フックを通る経路）を使ってください（REFACTORING_PLAN Phase 1 / T8）。");
    }

    @Test
    public void testM2FocusStateOwnersDoNotGrow() throws IOException {
        List<String> owners = new ArrayList<>();
        for (Path path : javaFiles(MAIN)) {
            if (FOCUS_STATE_FIELD.matcher(Files.readString(path)).find()) {
                owners.add(relative(path));
            }
        }
        assertAtMost("M2 フォーカス状態の持ち場", M2_MAX_FOCUS_STATE_OWNERS, owners,
                "ノードをキーにした対話状態は InteractionState に集めてください（STRUCTURE_PLAN S2）。");
    }

    @Test
    public void testM3ClientWebManagerPublicStaticDoesNotGrow() throws IOException {
        Path file = MAIN.resolve("client/ClientWebManager.java");
        int count = countMatches(Files.readString(file), "\\bpublic\\s+static\\b");
        assertMetricAtMost("M3 ClientWebManager の public static", M3_MAX_CLIENT_WEB_MANAGER_PUBLIC_STATIC,
                count, "セッションを 1 回引いたら、そのオブジェクトのメソッドにしてください（STRUCTURE_PLAN S3）。");
    }

    /**
     * M3f-9b（計画書 §1.18 決定 CE）: 描画の側（{@code client/renderer/}）はセッションが確定したフレーム（{@code SessionFrame}）だけを読み、
     * ビュー（DOM・可変の欄）と入力の状態を読まない。ビューの時計（{@code view().nowMs()}。描く時刻）だけは許す。HUD・追跡表示の論理の側は
     * {@code client.HudLogic} で論理のスレッドに置く。
     */
    @Test
    public void testDrawSideReadsOnlyCommittedFrames() throws IOException {
        List<String> found = new ArrayList<>();
        // 描画の側が使ってよいのはビューの描画の側の口（render・texture・frames・resize・openOutput・大きさ。M6f-7C）だけ。DOM・入力・論理の
        // 側の口（window・elements・input・load・stepLogic・invalidate）は読まない
        Pattern reads = Pattern.compile("\\.input\\(\\)|\\.view\\(\\)\\.(window|elements|input|load|stepLogic|invalidate|requestFrame|untilNextFrameMs)\\b"
                + "|\\bview\\.(window|elements|input|load|stepLogic|invalidate)\\(");
        try (Stream<Path> files = Files.walk(MAIN.resolve("client/renderer"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String[] lines = Files.readString(p).split("\\R");
                for (int i = 0; i < lines.length; i++) {
                    if (reads.matcher(lines[i]).find()) found.add(mainRelative(p) + ":" + (i + 1) + "  " + lines[i].trim());
                }
            }
        }
        assertAtMost("M3f-9b 描画の側がビュー・入力を読む箇所", 0, found,
                "描画の側は SessionContext#frame（確定したフレームと事実）とビューの描画の側の口を読む。論理の側の仕事は SessionContext#post で論理の側へ。");
    }

    @Test
    public void testM4BindingInterpretersDoNotGrow() throws IOException {
        List<String> interpreters = new ArrayList<>();
        for (Path path : mainFilesUnderClientRoot()) {
            String rel = mainRelative(path);
            String content = Files.readString(path);
            boolean hasTemplate = content.contains("\"{{\"");
            boolean hasI18n = content.contains("data-i18n");
            boolean hasVirtualList = content.contains("data-scroll-y")
                    || content.contains("data-container-width")
                    || content.contains("data-visible-rows");
            if (hasTemplate || hasI18n || hasVirtualList || bindingAttributeCount(content) >= 2) {
                if (!interpreters.contains(rel)) interpreters.add(rel);
            }
        }
        assertAtMost("M4 テンプレート・バインディングの解釈（MOD の側）", M4_MAX_BINDING_INTERPRETERS, interpreters,
                "画面の状態の束縛はエンジンの公開の状態（View#state）、MOD の宣言（pub/sub・HUD・テンプレート変数）は MOD の dom パッケージの 1 か所"
                        + "（M6f-7D）に寄せてください（STRUCTURE_PLAN S6）。");
    }

    @Test
    public void testM5PipelineBuildersDoNotGrow() throws IOException {
        List<String> builders = new ArrayList<>();
        for (Path path : javaFiles(MAIN)) {
            if (NEW_PIPELINE.matcher(Files.readString(path)).find()) builders.add(relative(path));
        }
        assertAtMost("M5 スタイル→レイアウト→ディスプレイリストの組み立て", M5_MAX_PIPELINE_BUILDERS, builders,
                "組み立ては V3Frame の 1 つにしてください（1 回だけのフレームは FrameRender から V3Frame を使う。STRUCTURE_PLAN S7）。");
    }

    @Test
    public void testM6InputEntryPointsDoNotGrow() throws IOException {
        List<String> missing = new ArrayList<>();
        List<String> found = new ArrayList<>();
        for (String entry : INPUT_ENTRY_POINTS) {
            Path path = resolveMain(entry);
            if (Files.isRegularFile(path)) {
                found.add(entry);
            } else {
                missing.add(entry);
            }
        }
        assertTrue(missing.isEmpty(), "入力経路の番人が見ているファイルがありません: " + missing);
        assertAtMost("M6 入力をイベントに変える経路", M6_MAX_INPUT_ENTRY_POINTS, found,
                "ホストごとの座標変換だけを残し、入力処理は 1 本にしてください（STRUCTURE_PLAN S4）。");
    }

    /** 入力の合成は :core の {@code UiInput} だけ（:core の側は StructurePlanRatchetTest#inputSynthesisIsCentralized）。MOD の入力の層は座標を変えて渡すだけ。 */
    @Test
    public void testInputSynthesisIsCentralized() throws IOException {

        List<String> violations = new ArrayList<>();
        for (String legacy : List.of(
                "client/ClientScreenInteractionManager.java",
                "client/gui/EnderScreenDelegate.java")) {
            String content = Files.readString(resolveMain(legacy));
            for (String marker : List.of("CoreEvent.pointer", "CoreEvent.mouse", "CoreEvent.click", "core.dom.node.StandardDefaultActions")) {
                if (content.contains(marker)) {
                    violations.add(legacy + " → " + marker);
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "入力イベントの合成が UiInput の外に残っています:\n  " + String.join("\n  ", violations));
    }

    /**
     * 部品（コンポーネント）単位のパッケージ名: {@code core.paint.model} / {@code core.paint.gpu} は {@code core.paint} の内側として 1 つに数える
     * （S5: 型の置き場を層の内側のサブパッケージへ分けても、部品の外へ漏れていない入れ子型は漏れとみなさない）。
     */
    private static String componentOf(String pkg) {
        java.util.regex.Matcher m = Pattern.compile("^(io\\.github\\.bulixengine\\.core\\.[a-z0-9]+)(?:\\..*)?$").matcher(pkg);
        return m.matches() ? m.group(1) : pkg;
    }

    @Test
    public void testM7CrossPackageNestedTypesDoNotGrow() throws IOException {
        Map<String, NestedType> nested = collectNestedTypes();
        Map<String, Set<String>> references = new LinkedHashMap<>();
        nested.keySet().forEach(key -> references.put(key, new LinkedHashSet<>()));

        for (Path path : javaFiles(MAIN)) {
            String content = Files.readString(path);
            String pkg = componentOf(packageOf(content, path));
            for (Map.Entry<String, NestedType> entry : nested.entrySet()) {
                NestedType type = entry.getValue();
                if (pkg.equals(componentOf(type.ownerPackage))) continue;
                Pattern qualified = Pattern.compile("\\b" + Pattern.quote(type.owner) + "\\."
                        + Pattern.quote(type.name) + "\\b");
                if (qualified.matcher(content).find()) {
                    references.get(entry.getKey()).add(pkg);
                }
            }
        }

        List<String> leaked = new ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : references.entrySet()) {
            if (entry.getValue().size() >= 2) {
                NestedType type = nested.get(entry.getKey());
                leaked.add(entry.getKey() + " [" + componentOf(type.ownerPackage) + "] ← "
                        + String.join(", ", entry.getValue()));
            }
        }
        assertAtMost("M7 2 つ以上のパッケージから参照される入れ子型", M7_MAX_CROSS_PACKAGE_NESTED_TYPES, leaked,
                "複数の層から使う型はトップレベルへ出してください（STRUCTURE_PLAN S8・CONTRIBUTING）。");
    }

    // ------------------------------------------------------------------
    // 文書・テストの置き場所（S8）
    // ------------------------------------------------------------------

    @Test
    public void testTestPackagesFollowMainPackages() throws IOException {
        Set<String> mainPackages = new HashSet<>();
        for (Path path : javaFiles(MAIN)) {
            mainPackages.add(packageOf(Files.readString(path), path));
        }

        List<String> violations = new ArrayList<>();
        for (Path path : javaFiles(TEST)) {
            String pkg = packageOf(Files.readString(path), path);
            if (pkg.equals("io.github.bulixengine.wpt") || pkg.startsWith("io.github.bulixengine.wpt.")) {
                continue; // WPT の移植ハーネスはテスト専用のパッケージ
            }
            boolean covered = mainPackages.contains(pkg)
                    || mainPackages.stream().anyMatch(main -> main.startsWith(pkg + "."))
                    || enginePackageOnClasspath(pkg); // MOD の型を :core の型と組み合わせて試すテストは :core のパッケージに置ける
            if (!covered) {
                violations.add(relative(TEST.getParent().getParent().getParent()) + "/"
                        + relative(path) + " → " + pkg);
            }
        }
        assertTrue(violations.isEmpty(),
                "本体に対応するパッケージが無いテストがあります。テストのパッケージを本体に合わせてください:\n  "
                        + String.join("\n  ", violations));
    }

    // ------------------------------------------------------------------
    // サーバー・ネットワーク（T7 / S11）
    // ------------------------------------------------------------------

    @Test
    public void testServerSessionAttributesAreNotParallelMaps() throws IOException {
        Path sessionManagerPath = MAIN.resolve("server/WebSessionManager.java");
        assertTrue(Files.isRegularFile(sessionManagerPath));
        String content = Files.readString(sessionManagerPath);
        assertFalse(content.contains("SESSION_VIEWERS"),
                "SESSION_VIEWERS は WebSession のフィールドへ集約してください（STRUCTURE_PLAN S11）。");
        assertFalse(content.contains("SESSION_OWNERS"),
                "SESSION_OWNERS は WebSession のフィールドへ集約してください（STRUCTURE_PLAN S11）。");
    }

    @Test
    public void testScriptingBridgeHoldsNoGlobalProviderMap() throws IOException {
        Path bridgePath = MAIN.resolve("api/EnderFrameScriptingBridge.java");
        assertTrue(Files.isRegularFile(bridgePath));
        String content = Files.readString(bridgePath);
        assertFalse(content.contains("GLOBAL_PROVIDERS"),
                "GLOBAL_PROVIDERS は WebSessionManager へ集約し、窓口クラスはステートレスにしてください（STRUCTURE_PLAN S11）。");
    }

    @Test
    public void testSingleMutationPipelineWithoutDomPatch() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path path : javaFiles(MAIN)) {
            String content = Files.readString(path);
            if (content.contains("\"dom_patch\"")) {
                violations.add(mainRelative(path) + " が \"dom_patch\" を参照しています");
            }
        }
        assertTrue(violations.isEmpty(),
                "差分の送り方は dom_mutations 1 系統にしてください（STRUCTURE_PLAN S11）:\n  "
                        + String.join("\n  ", violations));
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private static List<Path> javaFiles(Path root) throws IOException {
        assertTrue(Files.isDirectory(root),
                "ソースディレクトリが見つかりません: " + root.toAbsolutePath()
                        + " (テストはプロジェクトルートを作業ディレクトリとして実行してください)");
        List<Path> result = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java"))
                    .forEach(result::add);
        }
        result.sort(null);
        return result;
    }

    /** MAIN 相対のファイル。 */
    private static Path resolveMain(String relative) {
        return MAIN.resolve(relative);
    }

    /** {@code client/} の直下（{@code client/gui/} を除く）。解釈の 1 か所は :core の core/dom にあり、MOD の側は 0。 */
    private static List<Path> mainFilesUnderClientRoot() throws IOException {
        List<Path> files = new ArrayList<>();
        for (Path path : javaFiles(MAIN)) {
            String rel = mainRelative(path);
            if (rel.startsWith("client/") && !rel.startsWith("client/gui/")) files.add(path);
        }
        return files;
    }

    /** テストの依存（:core 系）が持つパッケージか（:core のファイルは読まず、クラスパスで確かめる）。 */
    private static boolean enginePackageOnClasspath(String pkg) {
        return ArchitectureTest.class.getClassLoader().getResource(pkg.replace('.', '/')) != null;
    }

    private static int bindingAttributeCount(String content) {
        int count = 0;
        for (String attribute : List.of(
                "\"data-model\"", "\"data-bind\"", "\"data-if\"", "\"data-show\"",
                "\"data-for\"", "\"data-list\"", "\"data-class\"", "\"data-channel\"",
                "\"data-hud-\"", "\"data-tracker-\"")) {
            if (content.contains(attribute)) count++;
        }
        return count;
    }

    private static Map<String, NestedType> collectNestedTypes() throws IOException {
        Map<String, NestedType> nested = new LinkedHashMap<>();
        for (Path path : javaFiles(MAIN)) {
            String content = Files.readString(path);
            String pkg = packageOf(content, path);
            if (pkg.startsWith("com.nishiyu.enderframelib.api")) continue;
            String owner = path.getFileName().toString().replace(".java", "");
            Matcher matcher = NESTED_TYPE.matcher(content);
            while (matcher.find()) {
                String name = matcher.group(1);
                if (name.equals(owner)) continue;
                nested.putIfAbsent(owner + "." + name, new NestedType(owner, name, pkg));
            }
        }
        return nested;
    }

    private static String packageOf(String content, Path path) {
        Matcher matcher = PACKAGE.matcher(content);
        if (!matcher.find()) {
            fail("package 宣言がありません: " + path);
        }
        return matcher.group(1);
    }

    private static int countMatches(String content, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(content);
        int count = 0;
        while (matcher.find()) count++;
        return count;
    }

    private static String relative(Path path) {
        return path.toString().replace('\\', '/');
    }

    /** MAIN からの相対パス（`client/...` のような層判定に使う）。 */
    private static String mainRelative(Path path) {
        return relative(MAIN.relativize(path));
    }

    private static void assertAtMost(String metric, int limit, Collection<String> found, String advice) {
        if (found.size() > limit) {
            fail("【ラチェット違反】 " + metric + " が上限 " + limit + " を超えました（実測 " + found.size() + "）:\n  "
                    + String.join("\n  ", found)
                    + "\n" + advice);
        }
    }

    private static void assertMetricAtMost(String metric, int limit, int actual, String advice) {
        assertTrue(actual <= limit,
                "【ラチェット違反】 " + metric + " が上限 " + limit + " を超えました（実測 " + actual + "）。\n" + advice);
    }

    private record NestedType(String owner, String name, String ownerPackage) {
    }
}
