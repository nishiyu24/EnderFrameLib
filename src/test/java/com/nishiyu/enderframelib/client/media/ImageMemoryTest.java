package com.nishiyu.enderframelib.client.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.bulixengine.extension.EncodedImage;
import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.extension.SurfaceImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 画像の記憶（EF4-1）は、合計のバイトで抑え、使っている画像を取り直さない。 */
class ImageMemoryTest {
    private long now;
    private final ImageMemory memory = new ImageMemory(1000, () -> now);
    private final List<String> fetched = new ArrayList<>();

    private static HostImage image(int bytes) {
        return new EncodedImage(new byte[bytes]);
    }

    private HostImage ask(String name) {
        return memory.get(name, null, () -> fetched.add(name));
    }

    private static void collectGarbage(java.util.function.BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 50 && !done.getAsBoolean(); i++) {
            System.gc();
            Thread.sleep(10);
        }
        assertTrue(done.getAsBoolean());
    }

    @Test
    @DisplayName("上限を超えて読ませても、強く持つ合計は上限に収まり、最後に引いた画像が残る")
    void whatIsHeldStaysUnderTheLimit() throws Exception {
        for (int i = 0; i < 100; i++) {
            memory.arrived("image" + i, image(300));
            assertTrue(memory.held() <= 1000, "持っている量 " + memory.held());
        }
        collectGarbage(() -> memory.get("image0") == null);
        assertNotNull(memory.get("image99"));
        assertNotNull(memory.get("image97"));
    }

    @Test
    @DisplayName("ページが使っている画像は、溢れてもワールドを離れても取り直さない。使うページが無くなれば消える")
    void anImageInUseIsNotFetchedAgain() throws Exception {
        int[][] inUse = {new int[150]}; // エンジンは、使っている画像の配列を握り続ける
        memory.arrived("shown", SurfaceImage.of(15, 10, inUse[0]));
        for (int i = 0; i < 10; i++) memory.arrived("other" + i, image(600));
        memory.letGo();
        collectGarbage(() -> memory.get("other9") == null);
        assertEquals(SurfaceImage.of(15, 10, inUse[0]), ask("shown"), "同じ配列");
        assertEquals(List.of(), fetched);
        assertEquals(0, memory.held());
        inUse[0] = null;
        collectGarbage(() -> memory.get("shown") == null);
        assertNull(ask("shown"));
        assertEquals(List.of("shown"), fetched);
    }

    @Test
    @DisplayName("失敗は 30 秒・2 分・10 分と間を空けて取り直し、取れたら数え直す")
    void failuresAreRetriedLater() {
        long[] waits = {30_000, 120_000, 600_000, 600_000};
        for (long wait : waits) {
            fetched.clear();
            memory.arrived("broken", null);
            now += wait - 1;
            assertNull(ask("broken"));
            assertEquals(List.of(), fetched, "まだ取り直さない（" + wait + " ms）");
            assertFalse(memory.expected("broken"));
            now++;
            assertNull(ask("broken"));
            assertEquals(List.of("broken"), fetched);
        }
        memory.arrived("broken", image(1));
        memory.clear();
        memory.arrived("broken", null);
        now += 30_000;
        assertFalse(memory.failed("broken"));
    }

    @Test
    @DisplayName("同じ画像を待つ相手が何人いても、取得は 1 度で、全員に知らせる")
    void oneFetchAnswersEveryone() {
        Runnable a = () -> { }, b = () -> { };
        for (Runnable waiter : List.of(a, b, a)) assertNull(memory.get("slow", waiter, () -> fetched.add("slow")));
        assertEquals(List.of("slow"), fetched);
        memory.clear(); // 取得中に資源を読み直しても、待っている相手は忘れない
        assertTrue(memory.pending("slow"));
        assertEquals(Set.of(a, b), memory.arrived("slow", image(1)));
        assertFalse(memory.pending("slow"));
    }

    @Test
    @DisplayName("名前を作り続けるページでも、覚える名前の数は増え続けない")
    void theNumberOfNamesIsBounded() {
        memory.get("waiting", () -> { }, () -> { });
        for (int i = 0; i < ImageMemory.MAX_NAMES * 2; i++) memory.arrived("missing" + i, null);
        assertFalse(memory.failed("missing0"));
        assertTrue(memory.failed("missing" + (ImageMemory.MAX_NAMES * 2 - 1)));
        assertTrue(memory.pending("waiting"), "取得中の画像は忘れない");
    }
}
