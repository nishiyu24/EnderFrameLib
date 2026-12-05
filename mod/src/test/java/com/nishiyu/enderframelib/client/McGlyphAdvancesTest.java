package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.common.LogicLoop;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * M3f-9b: Minecraft の書体はセッションの論理のスレッドから引かない。字の送り幅は 256 字の塊ごとに Minecraft のスレッド（ここでは
 * 名前を付けた 1 本のスレッド）で写し、論理の側は写した表を足して幅を出す。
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
            });
            String latinAndKana = "Hello あいう";
            assertEquals(expected(latinAndKana, false), table.width(latinAndKana, false));
            assertEquals(expected(latinAndKana, true), table.width(latinAndKana, true), "太字は後半の表");
            assertEquals(List.of(0, 0x3040 / 256), copied, "塊ごとに 1 回だけ写す（ASCII と平仮名の 2 塊）");
            assertTrue(copiedOn.stream().allMatch("fake-render-thread"::equals), "写すのは Minecraft のスレッド");

            assertEquals(expected("ab", false) + expected("c", true), table.width("ab§lc", false) , 0f,
                    "§l から太字、§ と書式の字は幅に入れない");
            assertEquals(expected("a", true) + expected("b", false), table.width("a§cb", true), 0f, "色は太字を外す");
        } finally {
            ClientLogicThreads.useGame(LogicLoop.CALLER);
            game.shutdownNow();
        }
    }

    @Test
    void withoutAFontTheWidthIsUnknown() {
        McGlyphAdvances table = new McGlyphAdvances(index -> McGlyphAdvances.NO_FONT);
        assertTrue(table.width("abc", false) < 0f, "書体が無ければ負の値（呼び手が既定の測りへ落とす）");
    }
}
