package com.nishiyu.enderframelib.client;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * M3f-9b: Minecraft の書体はセッションの論理のスレッドから引かない。字の送り幅は 256 字の塊ごとに Minecraft のスレッド（ここでは
 * 名前を付けた 1 本のスレッド）でコピーし、論理の側はコピーした表を足して幅を出す。
 */
class McGlyphAdvancesTest {
    /** 字 cp の送り幅を cp % 7 + 1（太字は +1）とする書体の塊。 */
    private static float[] block(int index) {
        float[] out = new float[512];
        for (int i = 0; i < 256; i++) {
            out[i] = (index * 256 + i) % 7 + 1;
            out[256 + i] = out[i] + 1;
        }
        return out;
    }

    private static float expected(String text, boolean bold) {
        float sum = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            sum += cp % 7 + 1 + (bold ? 1 : 0);
        }
        return (float) Math.ceil(sum);
    }

    @Test
    void blocksAreCopiedOnceOnTheGameThreadAndSummedOnTheCaller() throws Exception {
        ExecutorService game = Executors.newSingleThreadExecutor(r -> new Thread(r, "fake-render-thread"));
        List<String> copiedOn = Collections.synchronizedList(new ArrayList<>());
        List<Integer> copied = Collections.synchronizedList(new ArrayList<>());
        ClientLogicThreads.useGame(game);
        try {
            McGlyphAdvances table = new McGlyphAdvances(index -> {
                copiedOn.add(Thread.currentThread().getName());
                copied.add(index);
                return block(index);
            }, () -> { });
            String latinAndKana = "Hello あいう";
            assertEquals(expected(latinAndKana, false), table.width(latinAndKana, false));
            assertEquals(expected(latinAndKana, true), table.width(latinAndKana, true), "太字は後半の表");
            assertEquals(List.of(0, 0x3040 / 256), copied, "塊ごとに 1 回だけコピーする（ASCII と平仮名の 2 塊）");
            assertTrue(copiedOn.stream().allMatch("fake-render-thread"::equals), "コピーするのは Minecraft のスレッド");

            assertEquals(expected("ab", false) + expected("c", true), table.width("ab§lc", false) , 0f,
                    "§l から太字、§ と書式の字は幅に入れない");
            assertEquals(expected("a", true) + expected("b", false), table.width("a§cb", true), 0f, "色は太字を外す");
        } finally {
            ClientLogicThreads.useGame(Runnable::run);
            game.shutdownNow();
        }
    }

    /**
     * Minecraft のスレッドが答えられない間（ビューが描く途中で論理の側を待っている。EF3-14）、待つのは合わせて 1 秒まで。答えが届けば、測り直して
     * 正しい幅になる。
     */
    @Test
    void aGameThreadThatCannotAnswerIsNotWaitedForAgainAndAgain() {
        List<Runnable> later = Collections.synchronizedList(new ArrayList<>());
        ClientLogicThreads.useGame(later::add);
        try {
            int[] again = {0};
            McGlyphAdvances table = new McGlyphAdvances(McGlyphAdvancesTest::block, () -> again[0]++);
            long t0 = System.nanoTime();
            for (String s : List.of("あ", "あ", "開く", "世界", "가", "a")) assertTrue(table.width(s, false) < 0f, "まだ分からない");
            long ms = (System.nanoTime() - t0) / 1_000_000;
            assertTrue(ms < 3_000, "字を測るたびに待った: " + ms + " ms");
            assertEquals(0, again[0]);
            List.copyOf(later).forEach(Runnable::run);
            assertEquals(1, again[0], "届いたら、測り直しを 1 度頼む");
            assertEquals(expected("世い", false), table.width("世い", false), "答えが届いた塊は、待たずに使う");
        } finally {
            ClientLogicThreads.useGame(Runnable::run);
        }
    }

    /** 先にコピーしておけば、論理の側は聞かない。既に待っている分は、そこで起きる。 */
    @Test
    void commonCharactersAreCopiedBeforeTheyAreAskedFor() throws Exception {
        List<Runnable> never = Collections.synchronizedList(new ArrayList<>());
        ClientLogicThreads.useGame(never::add);
        ExecutorService logic = Executors.newSingleThreadExecutor();
        try {
            List<Integer> copied = Collections.synchronizedList(new ArrayList<>());
            McGlyphAdvances table = new McGlyphAdvances(index -> {
                copied.add(index);
                return block(index);
            }, () -> { });
            var waiting = logic.submit(() -> table.width("a", false));
            while (never.isEmpty()) Thread.onSpinWait();
            table.fill(System.nanoTime());
            assertEquals(1, copied.size(), "時間が無くても 1 つは進み、そこで止まる");
            assertEquals(expected("a", false), waiting.get(900, java.util.concurrent.TimeUnit.MILLISECONDS), "待っていた側が、時間切れを待たずに起きる");
            table.fill(Long.MAX_VALUE / 2 + System.nanoTime());
            int all = copied.size();
            assertEquals(expected("Hello 開く…「世界」😀", true), table.width("Hello 開く…「世界」😀", true));
            table.fill(System.nanoTime());
            assertEquals(all, copied.size(), "コピーするのは 1 度だけ");
            assertEquals(all, copied.stream().distinct().count(), "同じ塊を 2 度コピーしない");
            assertEquals(1, never.size(), "先にコピーした後は、聞かない");
        } finally {
            logic.shutdownNow();
            ClientLogicThreads.useGame(Runnable::run);
        }
    }

    /** 漢字の多い文字列は塊が多い。塊ごとに待つと、その数だけゲームのスレッドを行き来する（EF3-7）。 */
    @Test
    void theMissingBlocksOfATextAreAskedForAtOnce() throws Exception {
        ExecutorService game = Executors.newSingleThreadExecutor();
        List<Runnable> asked = Collections.synchronizedList(new ArrayList<>());
        ClientLogicThreads.useGame(task -> {
            asked.add(task);
            game.execute(task);
        });
        try {
            McGlyphAdvances table = new McGlyphAdvances(McGlyphAdvancesTest::block, () -> { });
            String text = "機械の温度と圧力を調整する";
            assertEquals(expected(text, false), table.width(text, false));
            assertEquals(1, asked.size());
            assertEquals(expected(text, true), table.width(text, true));
            assertEquals(1, asked.size(), "コピーした塊は聞かない");
        } finally {
            ClientLogicThreads.useGame(Runnable::run);
            game.shutdownNow();
        }
    }

    /** 書体がまだ無い間は、コピーしたことにしない。 */
    @Test
    void fillingWaitsForTheFont() {
        boolean[] there = {false};
        McGlyphAdvances table = new McGlyphAdvances(index -> there[0] ? block(index) : McGlyphAdvances.NO_FONT, () -> { });
        table.fill(Long.MAX_VALUE / 2 + System.nanoTime());
        there[0] = true;
        table.fill(Long.MAX_VALUE / 2 + System.nanoTime());
        assertEquals(expected("a世界", false), table.width("a世界", false));
    }

    @Test
    void withoutAFontTheWidthIsUnknown() {
        McGlyphAdvances table = new McGlyphAdvances(index -> McGlyphAdvances.NO_FONT, () -> { });
        assertTrue(table.width("abc", false) < 0f, "書体が無ければ負の値（呼び手が既定の測りへ落とす）");
    }
}
