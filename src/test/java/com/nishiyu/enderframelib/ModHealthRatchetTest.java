package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * MOD の構造の規則チェック（M6a-2・決定 DL）。以前は :core の {@code ArchitectureHealthTest} ほかが MOD のソースも走査していた。:core の試験は
 * MOD を読まず、MOD の試験は :core のファイルを読まない形にしたので、MOD 自身に意味のある規則をここへ移した（走査の部品は MOD 側の
 * {@link ModRatchetSupport}・{@link ModPackageGraph}・{@link ModClassRefs}。M6f-7T）。
 *
 * <p>:core の内部の型の消した名前（{@code REMOVED_TYPES} ほか）は、MOD が使えばコンパイルが落ち、使い続ける内部の型は
 * {@value #INTERNAL_IMPORTS}（{@link #internalEngineTypesOnlyShrink}）に載るので、ここでは繰り返さない。テスト・開発用コードの
 * 内部参照は {@value #TEST_INTERNAL_IMPORTS}（{@link #testAndDevTestInternalEngineRefsOnlyShrink}）で別に締める。</p>
 */
class ModHealthRatchetTest {
    private static final Path MOD_MAIN = Path.of("src/main/java");
    private static final Path MOD_TEST = Path.of("src/test/java");
    private static final Path MOD_DEV_TEST = Path.of("src/devTest/java");
    private static final Path MOD_TEST_CLASSES = Path.of("build/classes/java/test");
    private static final Path MOD_DEV_TEST_CLASSES = Path.of("build/classes/java/devTest");
    /** ページを作る人のツールの MOD（EF13-7）。本体から移した物も、同じ決まりで見る。 */
    private static final Path DEVTOOLS = Path.of("src/devtools/java");
    private static final Path MOD_TREE = MOD_MAIN.resolve("com/nishiyu/enderframelib");
    private static final Path MOD_RESOURCES = Path.of("src/test/resources");
    static final String INTERNAL_IMPORTS = "mod-internal-imports.txt";
    static final String TEST_INTERNAL_IMPORTS = "mod-test-internal-imports.txt";
    static final String LINE_CEILINGS = "mod-line-ceilings.txt";
    static final int NEW_CLASS_MAX_LINES = 600;
    static final int LINE_SLACK = 50;

    /** エンジンの 7 つの公開面（M6f-1）。これら以外の {@code io.github.bulixengine.<pkg>.*} はすべて非公開として数える。 */
    static final Set<String> PUBLIC_ENGINE_FACES = Set.of("web", "ui", "host", "extension", "platform", "inspect", "testing");
    /** {@value #TEST_INTERNAL_IMPORTS} に書ける「段」。 */
    static final Set<String> TEST_STAGES = Set.of("M6f-7G-2", "M6f-7G-3", "M6f-7G-4");
    /** ソース中の {@code io.github.bulixengine.<top>...} の型名またはワイルドカード参照。 */
    private static final Pattern ENGINE_ANY_REF = Pattern.compile(
            "io\\.github\\.bulixengine\\.([a-z]\\w*(?:\\.[a-z]\\w*)*)\\.(?:([A-Z]\\w*)|\\*)");

    // ---- 行数（計画書 §1.4 決定 L・§1.6 決定 W）----

    @Test
    void classLineCountsAreBounded() throws IOException {
        Map<String, Integer> actual = new TreeMap<>();
        for (Path root : List.of(MOD_MAIN, DEVTOOLS)) for (Path f : ModRatchetSupport.javaFiles(root)) actual.put(ModRatchetSupport.rel(Path.of(""), f), ModRatchetSupport.codeLines(f));
        assertTrue(actual.size() >= 100, "走査したクラス数が少なすぎる: " + actual.size());
        Path table = MOD_RESOURCES.resolve(LINE_CEILINGS);
        if (ModRatchetSupport.UPDATE) {
            List<String> rows = new ArrayList<>();
            actual.forEach((k, v) -> { if (v > NEW_CLASS_MAX_LINES) rows.add(k + " | " + v); });
            ModRatchetSupport.write(table, "# MOD のクラス行数の上限（ModHealthRatchetTest）。形式: リポジトリ相対パス | 行数上限", rows);
        }
        Map<String, Integer> ceilings = new TreeMap<>();
        ModRatchetSupport.read(table, 2).forEach((k, v) -> ceilings.put(k, Integer.parseInt(v[0])));
        List<String> bad = new ArrayList<>();
        for (var e : actual.entrySet()) {
            int lines = e.getValue();
            Integer cap = ceilings.get(e.getKey());
            if (lines > 1000) bad.add("1,000 行を超えた: " + e.getKey() + " (" + lines + ")");
            else if (cap == null && lines > NEW_CLASS_MAX_LINES) bad.add("表に無いクラスが " + NEW_CLASS_MAX_LINES + " 行を超えた: " + e.getKey() + " (" + lines + ")");
            else if (cap != null && lines > cap) bad.add("上限を超えた: " + e.getKey() + " (" + lines + " > " + cap + ")");
            else if (cap != null && lines < cap - LINE_SLACK) bad.add("減ったので表を下げる: " + e.getKey() + " (" + cap + " → " + lines + ")");
        }
        for (String k : ceilings.keySet()) if (!actual.containsKey(k)) bad.add("表の行が古い（ファイルが無い）: " + k);
        assertEquals(List.of(), bad, "MOD のクラス行数（" + LINE_CEILINGS + "）");
    }

    @Test
    void noSuperclassHasExactlyOneChild() throws IOException {
        assertEquals(List.of(), ModRatchetSupport.singleChildSuperclasses(code(MOD_MAIN), code(MOD_DEV_TEST)), "1 つの子しか継がない上位クラスが増えた（行数は委譲の部品で満たす。決定 L）");
    }

    private static Map<String, String> code(Path root) throws IOException {
        Map<String, String> code = new TreeMap<>();
        for (Path f : ModRatchetSupport.javaFiles(root)) {
            code.put(ModRatchetSupport.rel(root, f), ModRatchetSupport.stripCommentsAndStrings(Files.readString(f, StandardCharsets.UTF_8), false));
        }
        return code;
    }

    // ---- プロセス共有の状態（計画書 §5-4）----

    /** :core の {@code ArchitectureHealthTest#PROCESS_SWITCH_READ} と同じ形。 */
    private static final Pattern PROCESS_SWITCH_READ = Pattern.compile(
            "\\b(Shortcut|EngineFlags|ContextFlags|ThreadLocal)\\b|\\bstatic\\s+volatile\\b|parentRelativeSource|\\b(ctx|context|current\\(\\))\\.flags\\(\\)");
    /**
     * プロセスに 1 つの状態を持つと決めた MOD のファイル（ゲームのクライアントとサーバーの登録簿ほか。分類と理由は
     * {@code ModStaticStateRatchetTest} の表）。切り替えを読まなくなったら外す。
     */
    static final Set<String> PROCESS_SWITCH_HOLDERS = Set.of(
            "api/EnderFrameAPI.java", "api/EnderFrameClientAPI.java", "api/config/EnderConfigManager.java", "client/ClientLogicThreads.java", "client/ClientViews.java",
            "client/McFonts.java", "client/PageScripting.java", "client/ServerLink.java",
            "client/media/MediaSettings.java", "config/ServerSettings.java",
            "network/EnderFrameNetwork.java",
            "resource/McResourceText.java");

    @Test
    void newCodeDoesNotReadProcessSwitches() throws IOException {
        List<String> bad = new ArrayList<>();
        Set<String> holders = new TreeSet<>();
        for (String hit : ModRatchetSupport.codeLineHits(MOD_TREE, PROCESS_SWITCH_READ)) {
            String file = hit.substring(0, hit.indexOf(':')).replace('\\', '/');
            if (PROCESS_SWITCH_HOLDERS.contains(file)) holders.add(file);
            else bad.add(hit);
        }
        for (String h : PROCESS_SWITCH_HOLDERS) if (!holders.contains(h)) bad.add("一覧の行が古い（もう切り替えを読まない・無い。一覧から外す）: " + h);
        assertEquals(List.of(), bad, "プロセス共有の切り替え・可変状態を読んでいる（状態は 1 セッション・1 ビューに閉じる。プロセスに 1 つなら一覧と ModStaticStateRatchetTest の表へ）");
    }

    /**
     * 既知のパッケージ循環（M6f-7T で :core の {@code PackageGraph} が {@code io.github.bulixengine.} のみを走査していたため
     * 未検出だった既存の SCC をラチェット化。減ったらここも絞る）。
     */
    static final List<Set<String>> KNOWN_PACKAGE_CYCLES = List.of(
            Set.of("client", "client.renderer")); // client.media は M6f-7G-3、content・server は EF8-2、client.gui・client.renderer.surface は EF8-6 で抜けた

    @Test
    void packagesHaveNoCycles() throws IOException {
        List<TreeSet<String>> actual = ModPackageGraph.cycles(ModPackageGraph.graph(MOD_TREE));
        List<Set<String>> actualNormalized = actual.stream().map(s -> (Set<String>) s).toList();
        assertEquals(KNOWN_PACKAGE_CYCLES, actualNormalized,
                "MOD のパッケージ循環が既知の一覧と違う（新しい循環・拡大は不可、解消したら一覧を絞る）");
        assertEquals(List.of(), ModPackageGraph.cycles(ModPackageGraph.graph(DEVTOOLS.resolve("com/nishiyu/enderframelib"))), "DevTools のパッケージ循環");
    }

    // ---- イベントの受け手（EF8-6）----

    private static final Pattern TYPE_INITIALIZER = Pattern.compile("\\bstatic\\s*\\{");
    private static final Pattern LISTENS = Pattern.compile("\\.(addListener|listen|register)\\s*\\(");

    /** 型の初期化の中で受け手を登録するか。{@code code} は注釈と文字列を除いたもの。 */
    static boolean listensInTypeInitializer(String code) {
        Matcher m = TYPE_INITIALIZER.matcher(code);
        while (m.find()) {
            int depth = 1, end = m.end();
            while (depth > 0 && end < code.length()) {
                char c = code.charAt(end++);
                if (c == '{') depth++;
                else if (c == '}') depth--;
            }
            if (LISTENS.matcher(code.substring(m.end(), end)).find()) return true;
        }
        return false;
    }

    /** 受け手は起動の型（{@code EnderFrameLib}・{@code EnderFrameClientInit}）から登録する。型の初期化で登録すると、最初に触った所で時期が決まる。 */
    @Test
    void typeInitializersRegisterNoListeners() throws IOException {
        assertTrue(listensInTypeInitializer("class A { static { try { BUS.addListener(A::tick); } catch (Throwable t) { } } }"), "規則チェックが登録を見つけない");
        assertFalse(listensInTypeInitializer("class A { static { X.add(1); } static void start() { BUS.addListener(A::tick); } }"), "規則チェックが、メソッドの中の登録まで数える");
        List<String> bad = new ArrayList<>();
        for (Path root : List.of(MOD_MAIN, DEVTOOLS, Path.of("src/mc"))) {
            for (Path f : ModRatchetSupport.javaFiles(root)) {
                if (listensInTypeInitializer(ModRatchetSupport.stripCommentsAndStrings(Files.readString(f, StandardCharsets.UTF_8), false))) bad.add(ModRatchetSupport.rel(root, f));
            }
        }
        assertEquals(List.of(), bad, "型の初期化でイベントの受け手を登録している（起動の型から 1 度呼ぶ）");
    }

    // ---- ネイティブ・外部プロセス（M6e・M6i ④・決定 BD）----

    @Test
    void bundlesNoNativeLibrariesAndRunsNoHttpServer() throws IOException {
        List<String> bad = new ArrayList<>();
        Path res = Path.of("src/main/resources");
        try (Stream<Path> files = Files.walk(res)) {
            files.filter(Files::isRegularFile).map(p -> res.relativize(p).toString().replace('\\', '/'))
                    .filter(p -> p.matches("(?i).*\\.(dll|so|dylib|jnilib)(\\.\\d+)*$")).forEach(p -> bad.add("同梱のネイティブ: " + p));
        }
        for (Path f : ModRatchetSupport.javaFiles(MOD_MAIN)) {
            if (ModRatchetSupport.stripCommentsAndStrings(Files.readString(f, StandardCharsets.UTF_8), false).contains("com.sun.net.httpserver")) {
                bad.add(f.getFileName() + " が jdk.httpserver を使う");
            }
        }
        assertFalse(Files.readString(Path.of("build.gradle")).contains("--enable-native-access"), "MOD は FFM を求めない（JNA 版の口。決定 BD）");
        assertEquals(List.of(), bad, "同梱のネイティブ・MOD の HTTP サーバーが戻った（動画は Java の分離器と OS のデコーダ。lunex_video.dll と中継は M6i ④ で消した）");
    }

    private static void assertFalse(boolean v, String message) {
        assertTrue(!v, message);
    }

    // ---- ホストとしての規則（M3a・M4・M3b・M3d）----

    /** MOD だけが持っていたテキスト欄の編集の型（M4-3a で消した。編集は :core の TextEditController）。 */
    static final List<String> M4_3A_DELETED_TYPES = List.of("WebTextInputHost", "TextareaEditor", "TextEditState",
            "WebFocusNavigator", "WebSelectDropdownWidget");
    /** M3a で消した MOD の旧レンダラの型と、旧レンダラへ切り替える設定。M4-4a で消したホストが継ぐビュー {@code UiView}。 */
    static final List<String> LEGACY_MOD_TYPES = List.of(
            "DisplayItemDrawer", "LayerCompositor", "WebSdfShader", "TextElementRenderer", "OutlineTextRenderer",
            "BackgroundRenderer", "ControlElementRenderer", "MediaElementRenderer", "RoundedRectRasterizer", "RasterTextures",
            "CoreGpuSurface", "McMediaImages", "useCoreBackend", "useSdfShader", "UiView", "RenderMeta", "RenderHints");

    @Test
    void removedModTypesStayGone() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path root : List.of(MOD_MAIN, MOD_TEST)) {
            for (String hit : ModRatchetSupport.typeNameHits(root, M4_3A_DELETED_TYPES)) bad.add(root + "/" + hit);
            for (String hit : ModRatchetSupport.typeNameHits(root, LEGACY_MOD_TYPES)) bad.add(root + "/" + hit);
        }
        assertEquals(List.of(), bad, "MOD の消した型が戻った（編集は TextEditController、描くのは :core の描画、ホストは EngineView を持つ）");
    }

    /** セッションを作ってよいファイル（開く口: パケットとクライアントの API・画面の結び・サーバーを通さないページ・ツールチップのページの入れ物。面を描く側は、届くのを待つ。EF8-1・EF2-18）。ほかは {@code getSession} で引く。 */
    static final Set<String> SESSION_OPENERS = Set.of("client/ClientWebManager.java", "client/boot/EnderFrameClientAPIImpl.java", "client/boot/ServerPackets.java",
            "client/gui/EnderScreenDelegate.java", "client/gui/OwnPage.java", "client/gui/ScreenPage.java", "client/tooltip/TipPage.java");

    @Test
    void sessionsAreCreatedOnlyByTheOpeners() throws IOException {
        Set<String> found = new TreeSet<>();
        for (String hit : ModRatchetSupport.codeLineHits(MOD_TREE.resolve("client"), Pattern.compile("\\bgetOrCreateSession\\s*\\("))) {
            found.add("client/" + hit.substring(0, hit.indexOf(':')).replace('\\', '/'));
        }
        assertEquals(new TreeSet<>(SESSION_OPENERS), found, "セッションを作る口が一覧と違う（触るだけの所は getSession を使う。使わなくなったら一覧から外す）");
    }

    @Test
    void hostRulesHold() throws IOException {
        List<String> bad = new ArrayList<>();
        // M4-3b: select の一覧とフォーカスの規則を直接持たない（SelectController・InputFocus を通す）
        for (String hit : ModRatchetSupport.codeLineHits(MOD_MAIN, Pattern.compile("\\bEditBox\\b|\\bSelectPopup\\b|\\bUiFocus\\."))) bad.add("M4-3b " + hit);
        // M3d-6: 描画の側が補間の表を持たない
        for (String hit : ModRatchetSupport.codeLineHits(MOD_MAIN, Pattern.compile("\\bAnimatedValues\\b"))) bad.add("M3d-6 " + hit);
        // M4-6b: 描画のコードはセッションの論理を走らせない（描画の前の ClientWebManager#beginFrame で済ませる）
        for (String hit : ModRatchetSupport.codeLineHits(MOD_TREE.resolve("client/renderer"), Pattern.compile(
                "\\b(processRenderQueue|beginFrame|flushInvalidation|tickSessionLocalVariables|tickTemplateVariables|prepareFrame)\\s*\\("))) {
            bad.add("M4-6b client/renderer/" + hit);
        }
        // M3b-4c: ホストはビューの表示項目の列を読まない（描くのは EngineView#renderFrame、位置は EngineView#locate）
        for (String hit : ModRatchetSupport.codeLineHits(MOD_MAIN, Pattern.compile(
                "\\.(renderCache|relativeElements)\\(\\)|SoftwareRendering\\.displayList\\(|\\.renderDocument\\(|> relativeElements\\(|\\bdisplayList\\(String|\\.drawList\\(\\)"))) {
            bad.add("M3b-4c " + hit);
        }
        // M4-4a: ホストはビューを継がずに持つ
        for (String hit : ModRatchetSupport.codeLineHits(MOD_MAIN, Pattern.compile("\\bextends\\s+EngineView\\b"))) bad.add("M4-4a " + hit);
        // EF2-19: Minecraft のスレッドは、ページの入力の状態をコピーから読む（エンジンに直接聞くと、ページの仕事を Minecraft のスレッドが引き受ける）
        for (Path root : List.of(MOD_MAIN, Path.of("src/mc"))) {
            for (String hit : ModRatchetSupport.codeLineHits(root, Pattern.compile("\\binput\\(\\)\\.(focus|pointerCapture|pointerLock|tooltip|edit|drag)\\(\\)"))) bad.add("EF2-19 " + hit);
        }
        assertEquals(List.of(), bad, "MOD がホストの規則を破った");
    }

    /** GL の実装（{@code gl}・{@code lwjgl}。M6f-7A で {@code core.paint.gl} から移した）を参照する MOD のファイル（M3a で MOD の描画をこれ 1 本にした）。 */
    @Test
    void glPackageIsImportedOnlyByTheHostSurface() throws IOException {
        Pattern gl = Pattern.compile("io[.]github[.]bulixengine[.](gl|lwjgl)[.]");
        Set<String> found = new TreeSet<>();
        for (Path f : ModRatchetSupport.javaFiles(MOD_TREE)) if (gl.matcher(Files.readString(f)).find()) found.add(ModRatchetSupport.rel(MOD_TREE, f));
        // M6f-7C: セッションは公開の View で描く（GPU は HostGpu.openGl でビューに渡す）。MOD はエンジンの GL の実装を名指さない
        assertEquals(Set.of(), found, "GL の実装を参照する MOD のファイルが一覧と違う（増やさない）");
    }

    /** 種類ごとの分岐は ElementType の分類メソッドを使う（:core の ElementTypeClassificationTest と同じ名前）。 */
    @Test
    void noElementTypeCaseLabels() throws IOException {
        List<String> offenders = new ArrayList<>();
        List<String> labels = List.of("CANVAS", "VIDEO", "CIRCLE_BORDER", "ROUNDED_BORDER");
        for (Path p : ModRatchetSupport.javaFiles(MOD_MAIN)) {
            List<String> lines = Files.readAllLines(p);
            for (int i = 0; i < lines.size(); i++) {
                String l = lines.get(i).trim();
                if (!l.startsWith("case ")) continue;
                for (String t : labels) {
                    if (l.startsWith("case " + t + " ") || l.startsWith("case " + t + ",") || l.contains(", " + t + ",") || l.contains(", " + t + " ->")) {
                        offenders.add(p + ":" + (i + 1));
                        break;
                    }
                }
            }
        }
        assertEquals(List.of(), offenders, "種類の分岐は ElementType の分類メソッドを使う");
    }

    // ---- :core との境界（M6a-2・決定 DL）----

    /** {@code io.github.bulixengine.core.*}・{@code common.*}（:core の内部。{@code api.*} は公開）の型か、パッケージの {@code *}。 */
    private static final Pattern ENGINE_INTERNAL = Pattern.compile(
            "io\\.github\\.bulixengine\\.((?:core|common)(?:\\.[a-z]\\w*)*)\\.(?:([A-Z]\\w*)|\\*)");

    /** 台帳の「段」の欄に書ける値（計画書 §2.5 の M6f-1 の後で移す段。:core の PublicFaces#STAGES のうち済んでいない段）。 */
    static final Set<String> STAGES = Set.of("M6f-7"); // M6f-2・M6f-3A・M6f-4A・M6f-4B・M6f-4C・M6f-5A・M6f-5B・M6f-5C・M6f-6A・M6f-6B は済んだ（残る内部の参照は後の段の行）

    /** 利用例の試験の置き場（MOD の試験と、ゲームの中で回す GameTest）。 */
    private static final List<Path> USAGE_TEST_ROOTS = List.of(MOD_TEST, Path.of("src/gametest/java"));

    /**
     * MOD が使う :core の内部の型（import でも完全修飾名でも。注釈と文字列は数えない）と、使う MOD のファイルの数。表に無い型を
     * 使い始めたら落ちる（公開 API で書く）。使わなくなった・使うファイルが減ったら表を締める（{@code -Dratchet.update=true} で
     * 書き直す。段・移行先・試験は残る）。
     *
     * <p>各行は M6f-1 で決めた「移す段（M6f-2〜7）・移行先（削除なら {@code 削除:} と理由）・利用例の試験」を持つ（未分類 0）。試験は
     * MOD の試験のクラスで、その型か、型を使う MOD のクラス、またはそのクラスを直に使う MOD のクラスを名指す（名前だけの割り当てを
     * 許さない）。M6a-5 の前に {@code core.paint}・{@code core.dom} の行を 0 にし、M6f-7 で全ての行を 0 にする。</p>
     */
    @Test
    void internalEngineTypesOnlyShrink() throws IOException {
        Map<String, Set<String>> use = new TreeMap<>();
        Map<String, String> mainSources = new TreeMap<>();
        for (Path f : ModRatchetSupport.javaFiles(MOD_MAIN)) {
            String code = ModRatchetSupport.stripCommentsAndStrings(Files.readString(f, StandardCharsets.UTF_8), false);
            mainSources.put(simpleName(f), code);
            Matcher m = ENGINE_INTERNAL.matcher(code);
            while (m.find()) {
                use.computeIfAbsent(m.group(1) + "." + (m.group(2) == null ? "*" : m.group(2)), k -> new TreeSet<>()).add(ModRatchetSupport.rel(MOD_MAIN, f));
            }
        }
        Path table = MOD_RESOURCES.resolve(INTERNAL_IMPORTS);
        Map<String, String[]> listed = ModRatchetSupport.read(table, 5);
        if (ModRatchetSupport.UPDATE) {
            List<String> rows = new ArrayList<>();
            use.forEach((k, files) -> {
                String[] v = listed.get(k);
                rows.add(k + " | " + files.size() + " | " + (v == null ? "PENDING | PENDING | PENDING" : v[1] + " | " + v[2] + " | " + v[3]));
            });
            ModRatchetSupport.write(table, "# MOD が使う :core の内部の型（ModHealthRatchetTest）。形式: 型 | 使う MOD のファイル数 | 段 | 移行先 | 利用例の試験", rows);
            listed.clear();
            listed.putAll(ModRatchetSupport.read(table, 5));
        }
        Map<String, String> tests = new TreeMap<>();
        for (Path root : USAGE_TEST_ROOTS) {
            for (Path f : ModRatchetSupport.javaFiles(root)) {
                tests.put(simpleName(f), ModRatchetSupport.stripCommentsAndStrings(Files.readString(f, StandardCharsets.UTF_8), false));
            }
        }
        List<String> bad = new ArrayList<>();
        Map<String, Integer> byStage = new TreeMap<>();
        Set<String> users = new TreeSet<>();
        for (var e : use.entrySet()) {
            users.addAll(e.getValue());
            String[] v = listed.get(e.getKey());
            if (v == null) {
                bad.add("表に無い内部の型を使い始めた（公開 API で書く。要るなら段・移行先・試験を書いて表へ）: " + e.getKey() + " ← " + e.getValue());
                continue;
            }
            int cap = Integer.parseInt(v[0]);
            if (e.getValue().size() > cap) bad.add("使うファイルが増えた: " + e.getKey() + " (" + cap + " → " + e.getValue().size() + ") " + e.getValue());
            else if (e.getValue().size() < cap) bad.add("使うファイルが減ったので表を下げる: " + e.getKey() + " (" + cap + " → " + e.getValue().size() + ")");
            bad.addAll(rowProblems(e.getKey(), v, e.getValue(), mainSources, tests));
            byStage.merge(v[1], 1, Integer::sum);
        }
        for (String k : listed.keySet()) if (!use.containsKey(k)) bad.add("もう使わないので表から外す: " + k);
        System.out.println("MOD_INTERNAL_IMPORTS types=" + use.size() + " files=" + users.size() + " byStage=" + byStage);
        assertEquals(List.of(), bad, "MOD が使う :core の内部の型（" + INTERNAL_IMPORTS + "。計画書 M6a-2・M6f-1）");
    }

    /** 1 行の段・移行先・利用例の試験の誤り（{@code v} は数・段・移行先・試験。{@code files} は型を使う MOD のファイル）。 */
    static List<String> rowProblems(String key, String[] v, Set<String> files, Map<String, String> mainSources, Map<String, String> tests) {
        List<String> bad = new ArrayList<>();
        if (!STAGES.contains(v[1])) bad.add("段が無い（M6f-7）: " + key + " → " + v[1]);
        if (v[2].isBlank() || v[2].equals("PENDING")) bad.add("移行先か削除の理由が無い: " + key);
        else if (v[2].startsWith("削除") && !v[2].startsWith("削除:")) bad.add("削除は「削除: 理由」と書く: " + key);
        String test = tests.get(v[3]);
        if (test == null) {
            bad.add("利用例の試験が無い（MOD の試験のクラスの単純名）: " + key + " → " + v[3]);
            return bad;
        }
        Set<String> names = new TreeSet<>();
        String simple = key.substring(key.lastIndexOf('.') + 1);
        if (!simple.equals("*")) names.add(simple);
        for (String f : files) {
            String user = f.substring(f.lastIndexOf('/') + 1, f.length() - ".java".length());
            names.add(user);
            Pattern word = Pattern.compile("\\b" + Pattern.quote(user) + "\\b");
            mainSources.forEach((caller, code) -> {
                if (!caller.equals(user) && word.matcher(code).find()) names.add(caller);
            });
        }
        boolean named = names.stream().anyMatch(n -> Pattern.compile("\\b" + Pattern.quote(n) + "\\b").matcher(test).find());
        if (!named) bad.add(v[3] + " は " + key + " も、それを使う MOD のクラス（" + files.size() + " 個）とその呼び手も名指さない");
        return bad;
    }

    private static String simpleName(Path f) {
        String n = f.getFileName().toString();
        return n.substring(0, n.length() - ".java".length());
    }

    /** :core 系のモジュールのファイルを指す道（リポジトリ直下からの相対パス）。 */
    static final Pattern ENGINE_PATH = Pattern.compile("(?<![\\w.-])(core|core-gl|core-vulkan|core-lwjgl|core-desktop)/(src|build|demo|baseline)\\b");

    /** MOD の試験・開発コードとビルドは :core のファイルを道で読まない（{@code sourceSets.demo} も参照しない。M6f-7T）。 */
    @Test
    void testsAndBuildReadNoEngineFiles() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path root : List.of(MOD_TEST, MOD_DEV_TEST)) {
            for (Path f : ModRatchetSupport.javaFiles(root)) {
                Matcher m = ENGINE_PATH.matcher(ModRatchetSupport.stripCommentsAndStrings(Files.readString(f, StandardCharsets.UTF_8), true)
                        .replaceAll("(?m)^\\s*(import|package)\\s[^;]*;", ""));
                if (m.find()) bad.add(ModRatchetSupport.rel(root, f) + ": " + m.group());
            }
        }
        List<String> build = Files.readAllLines(Path.of("build.gradle"));
        for (int i = 0; i < build.size(); i++) {
            String line = build.get(i).replaceAll("//.*$", "");
            Matcher m = ENGINE_PATH.matcher(line);
            if (m.find()) bad.add("build.gradle:" + (i + 1) + ": " + m.group());
            if (line.contains("sourceSets.demo")) bad.add("build.gradle:" + (i + 1) + ": sourceSets.demo");
        }
        assertEquals(List.of(), bad, "MOD の試験・開発コード・ビルドが :core のファイルまたは demo sourceSet を参照している");
    }

    /** エンジンのビルドとつなぐ書き方（別のプロジェクト・合成ビルド・置き換え・チェックアウトの外への道）。 */
    static final Pattern BUILD_COUPLING = Pattern.compile(
            "project\\(\\s*['\"]:|evaluationDependsOn|includeBuild|dependencySubstitution|rootProject\\.(file|projectDir|layout)|\\brootDir\\b|['\"]\\.\\./");

    /** 別の版の Minecraft・NeoForge を、同じ build.gradle の別の名前のプロジェクトとして組む所（settings.gradle。EF7-3）。この形そのものだけを許す。 */
    static final Set<String> VERSION_PROJECT = Set.of("include other", "project(\":${other}\").projectDir = rootDir",
            "rootProject.projectDir = file('build/root')", "rootProject.projectDir.mkdirs()");

    /**
     * MOD は単独のビルド（M6f-7H-5）: 設定とビルドはエンジンのプロジェクト・出力・合成ビルド・置き換え・外のディレクトリを参照せず、
     * エンジンを版（{@code bulix_version}）で引いて jarJar で内包する。
     */
    @Test
    void theBuildResolvesTheEngineOnlyByVersion() throws IOException {
        List<String> bad = new ArrayList<>();
        for (String file : List.of("settings.gradle", "build.gradle", "gradle.properties")) {
            List<String> lines = Files.readAllLines(Path.of(file));
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).replaceAll("(//|^\\s*#).*$", "");
                if (file.equals("settings.gradle") && VERSION_PROJECT.contains(line.trim())) continue;
                Matcher m = BUILD_COUPLING.matcher(line);
                if (m.find() || line.trim().startsWith("include")) bad.add(file + ":" + (i + 1) + ": " + line.trim());
            }
        }
        assertEquals(List.of(), bad, "MOD のビルドがエンジンのビルドやチェックアウトにつながっている");
        String build = Files.readString(Path.of("build.gradle"));
        assertTrue(build.contains("jarJar(coordinates)") && build.contains("bulix_version"), "エンジンを版で引いて jarJar で内包する");
        assertTrue(Files.readString(Path.of("settings.gradle")).contains("rootProject.name"), "settings.gradle が単独のビルドを名乗る");
        assertTrue(Files.isRegularFile(Path.of("gradle/wrapper/gradle-wrapper.properties")), "単独で起動できる Gradle の wrapper を持つ");
    }

    @Test
    void buildCouplingGuardCatchesEachForm() {
        for (String s : List.of("api project(':core')", "evaluationDependsOn(':core-gl')", "includeBuild('../bulix')",
                "substitute module('x') using project(':y')", "rootProject.file('LICENSE')", "file(\"$rootDir/x\")", "url = file('../build/repo')")) {
            assertTrue(BUILD_COUPLING.matcher(s).find(), "拾う: " + s);
        }
        for (String s : List.of("api \"io.github.bulixengine:bulix-core:${bulix_version}\"", "from(file('LICENSE'))",
                "url = layout.buildDirectory.dir('repo')", "file(bulixRepo).toURI()")) {
            assertTrue(!BUILD_COUPLING.matcher(s).find(), "拾わない: " + s);
        }
    }

    /** ソース（コメント・文字列を除去済み）から非公開のエンジン参照（型名または {@code *}）を拾う。 */
    static Set<String> nonPublicEngineRefsInSource(String src) {
        String code = ModRatchetSupport.stripCommentsAndStrings(src, false);
        Set<String> out = new TreeSet<>();
        Matcher m = ENGINE_ANY_REF.matcher(code);
        while (m.find()) {
            String rel = m.group(1) + "." + (m.group(2) == null ? "*" : m.group(2));
            if (ModClassRefs.isNonPublicEngineType(rel, PUBLIC_ENGINE_FACES)) out.add(rel);
        }
        return out;
    }

    /**
     * MOD の {@code test}・{@code devTest} が参照する非公開エンジン型を、コンパイル済みクラスファイルとソースの両方から検査し、
     * {@value #TEST_INTERNAL_IMPORTS}（形式: {@code ソースセット/相対パス | 非公開型の数 | 段 | 理由}）で締める（M6f-7T）。
     * {@code devTest} は常に 0、{@code test} は 7G-2/7G-3/7G-4 待ちの行だけを残し、減らす一方。
     */
    @Test
    void testAndDevTestInternalEngineRefsOnlyShrink() throws IOException {
        assertTrue(ModClassRefs.countClassFiles(MOD_TEST_CLASSES) > 0, "test のクラス出力が空: " + MOD_TEST_CLASSES);
        assertTrue(ModClassRefs.countClassFiles(MOD_DEV_TEST_CLASSES) > 0, "devTest のクラス出力が空: " + MOD_DEV_TEST_CLASSES);

        Map<String, Set<String>> refsByFile = new TreeMap<>();
        collectTestInternalRefs("test", MOD_TEST, MOD_TEST_CLASSES, refsByFile);
        collectTestInternalRefs("devTest", MOD_DEV_TEST, MOD_DEV_TEST_CLASSES, refsByFile);

        Path table = MOD_RESOURCES.resolve(TEST_INTERNAL_IMPORTS);
        Map<String, String[]> listed = ModRatchetSupport.read(table, 4);
        if (ModRatchetSupport.UPDATE) {
            List<String> rows = new ArrayList<>();
            refsByFile.forEach((k, types) -> {
                if (types.isEmpty()) return;
                String[] v = listed.get(k);
                rows.add(k + " | " + types.size() + " | " + (v == null ? "PENDING | PENDING" : v[1] + " | " + v[2]));
            });
            ModRatchetSupport.write(table,
                    "# MOD の test・devTest が参照するエンジンの非公開型（ModHealthRatchetTest）。形式: ソースセット/相対パス | 非公開型の数 | 段 | 理由",
                    rows);
            listed.clear();
            listed.putAll(ModRatchetSupport.read(table, 4));
        }

        List<String> bad = new ArrayList<>();
        int devTestRefs = 0;
        for (var e : refsByFile.entrySet()) {
            String key = e.getKey();
            Set<String> types = e.getValue();
            if (types.isEmpty()) continue;
            if (key.startsWith("devTest/")) {
                devTestRefs++;
                bad.add("devTest は非公開エンジン型を参照してはならない: " + key + " → " + types);
                continue;
            }
            String[] v = listed.get(key);
            if (v == null) {
                bad.add("台帳に無い非公開参照: " + key + " (" + types.size() + ") → " + types);
                continue;
            }
            int cap = Integer.parseInt(v[0]);
            if (types.size() > cap) bad.add("非公開参照が増えた: " + key + " (" + cap + " → " + types.size() + ") → " + types);
            else if (types.size() < cap) bad.add("減ったので表を下げる: " + key + " (" + cap + " → " + types.size() + ") → " + types);
            if (!TEST_STAGES.contains(v[1])) bad.add("段が不正（M6f-7G-2/3/4）: " + key + " → " + v[1]);
            if (v[2].isBlank() || v[2].equals("PENDING")) bad.add("理由が無い: " + key);
        }
        for (String k : listed.keySet()) {
            if (k.startsWith("devTest/")) bad.add("devTest の行は置けない: " + k);
            Set<String> found = refsByFile.getOrDefault(k, Set.of());
            if (found.isEmpty()) bad.add("もう使わないので表から外す: " + k);
        }
        long testFiles = refsByFile.entrySet().stream().filter(e -> e.getKey().startsWith("test/") && !e.getValue().isEmpty()).count();
        System.out.println("MOD_TEST_INTERNAL_IMPORTS testFiles=" + testFiles + " devTestFiles=" + devTestRefs);
        assertEquals(List.of(), bad, "MOD の test・devTest の非公開エンジン参照（" + TEST_INTERNAL_IMPORTS + "）");
    }

    /**
     * 本番のクラスファイルもエンジンの公開の面だけを名指しする（M6f-7H-5）。配布 JAR では bulix-core が明示のモジュールとして載り、
     * export しないパッケージの型を名指しすると NeoForge の中で {@code IllegalAccessError} になる（コンパイルはクラスパスなので通ってしまう）。
     */
    @Test
    void mainClassFilesNameOnlyPublicEngineFaces() throws IOException {
        Path classes = Path.of("build/classes/java/main");
        assertTrue(ModClassRefs.countClassFiles(classes) > 100, "main のクラス出力が空: " + classes);
        Map<String, Set<String>> bad = new TreeMap<>();
        for (var e : ModClassRefs.scanEngineTypes(classes).entrySet()) {
            for (String type : e.getValue()) {
                if (ModClassRefs.isNonPublicEngineType(type, PUBLIC_ENGINE_FACES)) bad.computeIfAbsent(e.getKey(), k -> new TreeSet<>()).add(type);
            }
        }
        assertEquals(Map.of(), bad, "MOD の本番のクラスファイルがエンジンの非公開の型を名指ししている");
    }

    private static void collectTestInternalRefs(String sourceSet, Path srcRoot, Path classesRoot,
                                                Map<String, Set<String>> refsByFile) throws IOException {
        for (Path f : ModRatchetSupport.javaFiles(srcRoot)) {
            String rel = ModRatchetSupport.rel(srcRoot, f);
            if (rel.startsWith("com/nishiyu/enderframelib/")) rel = rel.substring("com/nishiyu/enderframelib/".length());
            String key = sourceSet + "/" + rel;
            Set<String> found = nonPublicEngineRefsInSource(Files.readString(f, StandardCharsets.UTF_8));
            if (!found.isEmpty()) refsByFile.computeIfAbsent(key, k -> new TreeSet<>()).addAll(found);
        }
        for (var e : ModClassRefs.scanEngineTypes(classesRoot).entrySet()) {
            String key = sourceSet + "/" + e.getKey();
            for (String type : e.getValue()) {
                if (ModClassRefs.isNonPublicEngineType(type, PUBLIC_ENGINE_FACES)) {
                    refsByFile.computeIfAbsent(key, k -> new TreeSet<>()).add(type);
                }
            }
        }
    }

    @Test
    void testInternalEngineGuardCatchesSourceAndBytecodeForms() {
        String src = """
                // io.github.bulixengine.core.CommentIgnored
                import io.github.bulixengine.core.media.VideoFeed;
                import io.github.bulixengine.common.*;
                import io.github.bulixengine.web.Element;
                import io.github.bulixengine.ui.UI;
                import io.github.bulixengine.host.BulixEngine;
                import io.github.bulixengine.extension.HostImage;
                import io.github.bulixengine.platform.GpuApi;
                import io.github.bulixengine.inspect.Snapshot;
                import io.github.bulixengine.testing.Harness;
                class Sample {
                    String s = "io.github.bulixengine.core.StringIgnored";
                    Object x = io.github.bulixengine.demo.blocks.BlocksApp.class;
                }
                """;
        assertEquals(Set.of("common.*", "core.media.VideoFeed", "demo.blocks.BlocksApp"),
                nonPublicEngineRefsInSource(src), "ソース中の import・*・FQN を拾い、コメント・文字列・7 公開面は無視");

        Set<String> bc = new TreeSet<>();
        ModClassRefs.collectInternalOrDescriptor("io/github/bulixengine/common/TestItems", bc);
        ModClassRefs.collectDescriptor("(Lio/github/bulixengine/core/net/SafeHttpClient;Lio/github/bulixengine/web/Element;)V", bc);
        ModClassRefs.collectInternalOrDescriptor("io/github/bulixengine/core/paint/Foo$Inner", bc);
        bc.removeIf(t -> !ModClassRefs.isNonPublicEngineType(t, PUBLIC_ENGINE_FACES));
        assertEquals(Set.of("common.TestItems", "core.net.SafeHttpClient", "core.paint.Foo"), bc,
                "バイトコードのクラス・記述子を拾い、内側クラスは外側へ畳み、公開面は無視");
    }

    @Test
    void engineGuardsCatchEachForm() {
        String slash = "/"; // 道の文字列をこのファイル自身に書かない（規則チェックが自分を拾わないように）
        for (String s : List.of("Path.of(\"core" + slash + "src/main/java/X.java\")", "\"core-gl" + slash + "build/libs\"", "'core" + slash + "baseline/x'")) {
            assertTrue(ENGINE_PATH.matcher(s).find(), "道を拾う: " + s);
        }
        for (String s : List.of("src/main/java", "my-core" + slash + "src", "a.core" + slash + "src", "core.paint.Foo")) {
            assertTrue(!ENGINE_PATH.matcher(s).find(), "道でないものは拾わない: " + s);
        }
        Matcher m = ENGINE_INTERNAL.matcher("import io.github.bulixengine.core.paint.SceneHit; import io.github.bulixengine.core.text.*;"
                + " io.github.bulixengine.common.EngineView.of(); io.github.bulixengine.ui.UI x;");
        List<String> keys = new ArrayList<>();
        while (m.find()) keys.add(m.group(1) + "." + (m.group(2) == null ? "*" : m.group(2)));
        assertEquals(List.of("core.paint.SceneHit", "core.text.*", "common.EngineView"), keys, "内部の型と * を拾い、公開 API は拾わない");
    }

    @Test
    void ledgerRowsNeedAStageADestinationAndARealUsageTest() {
        Map<String, String> main = Map.of("Painter", "class Painter { X x; }", "Screen", "class Screen { Painter p; }", "Other", "class Other {}");
        Map<String, String> tests = Map.of("ScreenTest", "new Screen()", "OtherTest", "new Other()", "XTest", "X.of()");
        Set<String> files = Set.of("com/x/Painter.java");
        assertEquals(List.of(), rowProblems("core.paint.X", new String[] {"1", "M6f-7", "host の口", "XTest"}, files, main, tests), "型を名指す");
        assertEquals(List.of(), rowProblems("core.paint.X", new String[] {"1", "M6f-7", "host の口", "ScreenTest"}, files, main, tests),
                "使う MOD のクラスを直に使うクラスを名指す");
        assertEquals(1, rowProblems("core.paint.X", new String[] {"1", "M6f-7", "host の口", "OtherTest"}, files, main, tests).size(),
                "関係の無い試験は落ちる");
        assertEquals(1, rowProblems("core.paint.X", new String[] {"1", "M6g", "host の口", "XTest"}, files, main, tests).size(), "知らない段");
        assertEquals(1, rowProblems("core.paint.X", new String[] {"1", "M6f-7", "PENDING", "XTest"}, files, main, tests).size(), "移行先が無い");
        assertEquals(1, rowProblems("core.paint.X", new String[] {"1", "M6f-7", "削除する", "XTest"}, files, main, tests).size(), "削除の理由の形");
        assertEquals(1, rowProblems("core.paint.X", new String[] {"1", "M6f-7", "host の口", "NoSuchTest"}, files, main, tests).size(), "無い試験");
    }
}
