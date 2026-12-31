package com.nishiyu.enderframelib.core;
import com.nishiyu.enderframelib.ModStaticFieldScan;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * MOD（{@code src/main/java}）の可変になりうる static 欄の振り分け（計画書 §1.16 の外れ 9・§3.5c の M3f-9a。{@code :core} の
 * {@code StaticStateRatchetTest} と同じ形で、検査器 {@link StaticFieldScan} を共有する）。
 *
 * <p>載っていない欄が増えたら失敗、載っているのに無くなった欄があっても失敗。不変の表（{@code IMMUTABLE_TABLE}）を除いた行の数は
 * {@link #MAX_CLASSIFIED} を超えない（M7-0・決定 CY: 上限以下なら通す。減っても上限を下げることは求めない）。
 * 面とセッションの描画の側の状態（前のフレームの値・汚れの印）は表に載せず、面（{@code MinecraftHostSurface.Surface}）とセッション
 * （{@code SessionContext}）の欄にする（{@link #drawSideStateStaysOnSurfacesAndSessions}）。</p>
 *
 * <p>分類:</p>
 * <ul>
 *   <li>{@code IMMUTABLE_TABLE}・{@code PURE_MEMO}・{@code PROCESS_RESOURCE}・{@code HOST_CONFIG}・{@code DIAGNOSTIC}: {@code :core} と同じ</li>
 *   <li>{@code GAME_REGISTRY}: NeoForge に登録したブロック・アイテムなど（起動で 1 度結ぶ）</li>
 *   <li>{@code CLIENT_STATE}: ゲームのクライアントに 1 つの登録簿と状態（セッション・ホログラム・マウス・照準）。描画の側の前の値は置かない</li>
 *   <li>{@code SERVER_STATE}: サーバーに 1 つの登録簿と状態（購読・同期・セッション）</li>
 *   <li>{@code TEST_SUPPORT}: ゲーム内テストだけが使う</li>
 *   <li>{@code PENDING}: 要対処（0 でなければならない）</li>
 * </ul>
 */
class ModStaticStateRatchetTest {

    /** 表の行数の上限（M3f-9a の実測。M3f-9b で論理のスレッドの実行器と Minecraft のスレッドへ戻す実行器を足した。M6i ④ で動画の中継の 4 行を消した。M6a-3 で :core から設定の 14 欄〔EnderConfigManager・EnderFrameBuiltInConfig〕を移した〔:core の上限は同じだけ下げた〕。M6f-7C で画面のセッションを公開の View へ移し、ワールドの面の入力を個体へ・API のタイマーをセッションへ移して 121 に下げた。M6f-7F で書体の登録の世代・@font-face の表を消し、Minecraft が描く中身の置き場を 1 つの個体の欄にして 118 に下げた。M6f-7G-1 で画像の寸法の登録簿〔ClientImageRegistry〕を消し、画像と SVG の取得の 4 欄を 2 欄にして 115 に下げた。EF2-9 で HUD の枠と差し込み口の 2 欄を一覧 1 つにして 114 に下げた。EF5-2 で設定の 13 欄を 1 つのエンティティにして 98 に下げた。EF6-3 でサーバーの設定の 1 欄を足し、tick の入口を 1 つにして 2 欄を消し 97 に下げた。EF8-6 でいつも空の集合と、登録済みの印を消し 95 に下げた。減ったら下げる。増やすなら、面・セッションの欄にできないかを先に考える）。 */
    static final int MAX_CLASSIFIED = 83;
    /** DevTools の分（EF13-11 で本体から移した物）。 */
    static final int MAX_CLASSIFIED_IN_DEVTOOLS = 7;

    static final List<String> CATEGORIES = List.of("IMMUTABLE_TABLE", "PURE_MEMO", "PROCESS_RESOURCE", "HOST_CONFIG",
            "GAME_REGISTRY", "CLIENT_STATE", "SERVER_STATE", "DIAGNOSTIC", "TEST_SUPPORT", "PENDING");

    private static Path mainRoot() {
        return Path.of("src/main/java/com/nishiyu/enderframelib");
    }

    /** 本体と DevTools の、分類の要る static 欄。 */
    private static Map<String, String> needsClass() throws IOException {
        Map<String, String> out = new TreeMap<>(ModStaticFieldScan.scan(mainRoot()).needsClass);
        out.putAll(ModStaticFieldScan.scan(Path.of("src/devtools/java/com/nishiyu/enderframelib")).needsClass);
        return out;
    }

    private static Map<String, String[]> readTable() throws IOException {
        try (InputStream in = ModStaticStateRatchetTest.class.getResourceAsStream("/mod-static-state-classification.txt")) {
            assertTrue(in != null, "mod-static-state-classification.txt がテストのリソースに無い");
            return ModStaticFieldScan.readTable(in);
        }
    }

    @Test
    void everyMutableLookingStaticFieldIsClassified() throws IOException {
        Map<String, String> needed = needsClass();
        Map<String, String[]> table = readTable();
        List<String> unclassified = new ArrayList<>();
        for (var e : needed.entrySet()) if (!table.containsKey(e.getKey())) unclassified.add(e.getKey() + "    // " + e.getValue());
        List<String> stale = new ArrayList<>();
        for (String k : table.keySet()) if (!needed.containsKey(k)) stale.add(k);
        assertTrue(unclassified.isEmpty(), "分類の無い static 欄（mod-static-state-classification.txt に「鍵 | 分類 | 理由」を足す。"
                + "面・セッションの状態なら面・セッションの欄にする）:\n  " + String.join("\n  ", unclassified));
        assertTrue(stale.isEmpty(), "表にあるが無くなった static 欄（表から消す）:\n  " + String.join("\n  ", stale));
    }

    @Test
    void classificationsAreValidAndNothingIsPending() throws IOException {
        List<String> bad = new ArrayList<>();
        List<String> pending = new ArrayList<>();
        for (var e : readTable().entrySet()) {
            String cat = e.getValue()[0];
            if (!CATEGORIES.contains(cat)) bad.add(e.getKey() + " → " + cat);
            if (cat.equals("PENDING")) pending.add(e.getKey());
            if (e.getValue()[1].isEmpty()) bad.add(e.getKey() + " → 理由が空");
        }
        assertTrue(bad.isEmpty(), "分類が不正: " + bad);
        assertTrue(pending.isEmpty(), "要対処（PENDING）が残っている: " + pending);
    }

    @Test
    void mutableClassifiedStaticFieldsStayBounded() throws IOException {
        Map<Boolean, Long> mutable = readTable().entrySet().stream().filter(e -> !e.getValue()[0].equals("IMMUTABLE_TABLE"))
                .collect(Collectors.partitioningBy(e -> e.getKey().startsWith("devtools/"), Collectors.counting()));
        long n = mutable.get(false), tools = mutable.get(true);
        assertTrue(tools <= MAX_CLASSIFIED_IN_DEVTOOLS, "DevTools の可変になりうる static 欄が増えた: " + tools + " > " + MAX_CLASSIFIED_IN_DEVTOOLS);
        assertTrue(n <= MAX_CLASSIFIED, "可変になりうる static 欄が増えた: " + n + " > " + MAX_CLASSIFIED
                + "（プロセス共有の状態を足す前に、面〔MinecraftHostSurface.Surface〕やセッション〔SessionContext〕の欄にできないかを考える）");
    }

    /**
     * 面とセッションの描画の側の状態は static に置かない（M3f-9a で直した 4 つ: 全部の面で 1 つの書体の世代・HUD に前に送った大きさ・
     * 汚れたセッションの集合・描画器を鍵にした面ごとの表）。名前が前の値・汚れの印の形の static 欄を {@code client.renderer} と
     * セッションの登録簿に置かない。
     */
    @Test
    void drawSideStateStaysOnSurfacesAndSessions() throws IOException {
        ModStaticFieldScan.Scan scan = ModStaticFieldScan.scan(mainRoot());
        List<String> found = new ArrayList<>();
        for (String key : scan.needsClass.keySet()) {
            String file = key.substring(0, key.indexOf('#'));
            String name = key.substring(key.indexOf('#') + 1);
            boolean drawSide = file.startsWith("client/renderer/") || file.equals("client/ClientWebManager.java");
            if (!drawSide) continue;
            if (name.matches("(?i)(last|painted|prev|dirty).*|.*(Generation|Dirty|_DIRTY|LAST_.*|DIRTY_.*)")) found.add(key);
        }
        assertTrue(found.isEmpty(), "面・セッションの描画の側の状態が static にある（面 Surface・セッション SessionContext の欄にする）: " + found);
    }
}
