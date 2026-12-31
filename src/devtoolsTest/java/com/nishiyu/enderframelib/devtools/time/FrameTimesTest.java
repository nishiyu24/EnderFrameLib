package com.nishiyu.enderframelib.devtools.time;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ゲーム全体のフレームの時間（EF13-16）。時計は手で進める。 */
class FrameTimesTest {
    private static final long MS = 1_000_000;

    private long now = 1;
    private final FrameTimes times = new FrameTimes(() -> now);
    private final FrameSections to = times.sections();

    private void run(String name, long ms) {
        to.push(name);
        now += ms * MS;
        to.pop();
    }

    /** 描くのに {@code render}、待つのに {@code idle} ミリ秒のフレーム。フレームの外に 1 ミリ秒。 */
    private void frame(long render, long idle) {
        to.startTick();
        run("tick", 1);
        to.push("render");
        run("world", render);
        now += MS; // 名前の無い処理
        to.pop();
        run("updateDisplay", idle);
        to.endTick();
        now += MS;
    }

    private void frames(int count, long render, long idle) { for (int i = 0; i < count; i++) frame(render, idle); }

    private static String names(List<FrameTimes.Part> parts) { return String.join(" ", parts.stream().map(p -> (p.name().isEmpty() ? "…" : p.name()) + "=" + p.ms()).toList()); }

    @Test
    @DisplayName("1 秒ごとに、間隔・CPU の仕事・内訳の平均を出す。内訳は長い順で、名前の無い残りも出る")
    void averagesEverySecond() {
        frames(FrameTimes.FIRST + 100, 4, 3);
        FrameTimes.Summary all = times.summary();
        assertEquals(10, all.frame(), 0.001);
        assertEquals(7, all.work(), 0.001, "待っていた時間は入れない");
        assertEquals("render=5.0 updateDisplay=3.0 tick=1.0", names(times.average()));
        FrameTimes.Part render = times.average().getFirst();
        assertEquals("world=4.0 …=1.0", names(render.inside()));
        assertEquals("/render/world", render.inside().getFirst().path());
    }

    @Test
    @DisplayName("一番遅いフレームの内訳は、その後の速いフレームで消えない。集め直すと消える")
    void remembersTheSlowestFrame() {
        frames(FrameTimes.FIRST + 10, 4, 3);
        frame(60, 0);
        frames(100, 4, 3);
        assertEquals(63, times.summary().worst(), 0.001);
        assertEquals("render=61.0 tick=1.0", names(times.slowest()));
        assertEquals("render", times.average().getFirst().name());
        assertTrue(times.average().getFirst().ms() < 6);
        int version = times.version();
        times.clear();
        assertTrue(times.version() > version);
        assertEquals(0, times.summary().frame());
        assertEquals(List.of(), times.slowest());
        assertEquals(0, times.lately(10).length);
    }

    @Test
    @DisplayName("パネル自身の時間は、間隔からも、外の処理からも除き、別に出す")
    void leavesThePanelOut() {
        for (int i = 0; i < FrameTimes.FIRST + 100; i++) {
            to.startTick();
            to.push("render");
            now += 4 * MS;
            to.aside();
            to.push("ignored");
            now += 5 * MS;
            to.pop();
            to.back();
            now += MS;
            to.pop();
            to.endTick();
        }
        assertEquals("render=5.0", names(times.average()));
        assertEquals(5, times.summary().frame(), 0.001);
        assertEquals(5, times.summary().panel(), 0.001);
    }

    @Test
    @DisplayName("名前を付けずに終わった処理や、フレームの外の処理があっても、次のフレームは正しい")
    void survivesUnevenSections() {
        to.push("outside");
        to.pop();
        for (int i = 0; i < FrameTimes.FIRST + 150; i++) {
            to.startTick();
            to.pop();
            run("render", 6);
            to.push("open");
            now += MS;
            to.endTick();
        }
        assertEquals(7, times.summary().frame(), 0.001);
        assertTrue(names(times.average()).startsWith("render=6.0"), names(times.average()));
    }

    @Test
    @DisplayName("図に出すのは直近の分だけで、古い順。遅い 1% は、遅い方から 1% の所")
    void givesTheLatestLengths() {
        frames(FrameTimes.FIRST + FrameTimes.KEPT, 4, 3);
        frame(20, 0);
        frame(30, 0);
        assertArrayEquals(new double[] {10, 23, 33}, times.lately(3), 0.001);
        frames(120, 4, 3);
        assertEquals(10, times.summary().slow(), 0.001);
        frames(20, 40, 0);
        frames(100, 4, 3);
        assertTrue(times.summary().slow() > 40);
    }
}
