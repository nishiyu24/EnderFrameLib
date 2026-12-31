package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceDetail;
import com.nishiyu.enderframelib.config.WorldRepaints;
import org.junit.jupiter.api.Test;

/**
 * ワールドの画面を、何枚・何回描き直すか（EF0-1 の場面 B・C を、窓を使わずに進める）。描画の仕事の量はこの回数で決まる。時間は機械とほかの仕事で
 * 揺れるので、ここで見るのは回数だけ。{@code MinecraftHostSurface.draw} と同じ順に、同じ関数を呼ぶ。
 */
class RepaintSequenceTest {
    /** 視野角 70 度の、射影の縦の倍率。 */
    private static final double SCALE = 1 / Math.tan(Math.toRadians(70) / 2);

    /** 幅 3 ブロックの画面 1 枚。 */
    private static final class Screen {
        Repaint repaint = Repaint.NEVER;
        double distance = 3;
        boolean moving = true, inUse, shownBefore;
        long content = 1, drawn = -1;
        final List<Integer> paints = new ArrayList<>();
    }

    private final RepaintTurns<Screen> turns = new RepaintTurns<>();
    private final Random random = new Random(1);
    private final List<Screen> screens = new ArrayList<>();
    private int frame, most;
    private double time;
    private WorldRepaints setting = WorldRepaints.AUTO;

    private Screen add(double distance) {
        Screen s = new Screen();
        s.distance = distance;
        screens.add(s);
        return s;
    }

    /** {@code fps} で {@code seconds} 秒進める。フレームの間隔は ±0.6 ms 揺れる。 */
    private void run(int fps, double seconds) { frames(fps, (int) Math.round(fps * seconds)); }

    private void frames(int fps, int count) {
        for (int i = 0; i < count; i++) {
            time += 1000.0 / fps;
            double now = time + (random.nextDouble() - 0.5) * 1.2;
            int painted = 0;
            for (Screen s : screens) {
                double share = SurfaceDetail.share(3, SCALE, s.distance);
                int every = SurfaceDetail.frameMs(setting.intervalMs(0), share);
                if (!turns.grants(s, s.repaint.next(now, every, s.content, true, s.inUse, s.shownBefore), s.repaint.age(now) * SurfaceDetail.weight(share))) continue;
                boolean changed = s.moving || s.drawn != s.content; // 変わっていなければビューは描かない
                s.repaint = s.repaint.after(now, s.content, changed);
                s.drawn = s.content;
                if (!changed) continue;
                s.paints.add(frame);
                turns.painted();
                painted++;
            }
            turns.endFrame();
            most = Math.max(most, painted);
            frame++;
        }
    }

    /** 描き直しの間が最も空いたフレームの数。 */
    private static int longestWait(Screen s) {
        int out = 0;
        for (int i = 1; i < s.paints.size(); i++) out = Math.max(out, s.paints.get(i) - s.paints.get(i - 1));
        return out;
    }

    /** プレイヤーが選んだ回数で描き直す。フレームの間隔が揺れても、1 回おきに飛ばさない（EF5-2）。 */
    @Test
    void theChosenRateIsTheRateSeen() {
        int[] perSecond = {5, 15, 30, 60, 60};
        WorldRepaints[] settings = {WorldRepaints.FPS_5, WorldRepaints.FPS_15, WorldRepaints.FPS_30, WorldRepaints.FPS_60, WorldRepaints.UNLIMITED};
        for (int i = 0; i < settings.length; i++) {
            RepaintSequenceTest scene = new RepaintSequenceTest();
            scene.setting = settings[i];
            Screen s = scene.add(3);
            scene.run(60, 10);
            assertEquals(perSecond[i], s.paints.size() / 10.0, perSecond[i] * 0.1 + 0.05, settings[i] + "（60 FPS。1 割早くてもよい）");
        }
    }

    /** 描き直しを待つ間も、音の緩衝（約 0.3 秒）が空になる前に音を足す（EF5-2。以前は描き直しの間隔ごとだった）。 */
    @Test
    void soundIsFedWhileTheRepaintsAreSlow() {
        Repaint r = new Repaint(1000, 1, true);
        double never = Double.NEGATIVE_INFINITY;
        assertFalse(r.soundDue(1020, never, 200), "描いたばかり");
        assertTrue(r.soundDue(1033, never, 200));
        assertFalse(r.soundDue(1050, 1033, 200));
        assertTrue(r.soundDue(1066, 1033, 200));
        assertTrue(r.soundDue(1016, never, 16), "速く描き直すページは、今までどおり");
    }

    /**
     * 遠くに小さく映る動く画面が何枚並んでも、目の前の画面を待たせない。小さい方も、止まったままにはならない（EF5-5。待った順だけで決めていた間は、
     * 遠くに 40 枚あると、目の前の画面が 30 回/秒から 4.5 回/秒に落ちた）。目の前の画面をいつも最後に描く、一番不利な並びで見る。
     */
    @Test
    void smallScreensFarAwayDoNotSlowDownTheNearOnes() {
        for (int far : new int[] {0, 40, 100}) {
            RepaintSequenceTest scene = new RepaintSequenceTest();
            List<Screen> small = new ArrayList<>();
            for (int i = 0; i < far; i++) small.add(scene.add(130)); // 長い辺が窓の高さの 1.6 %
            Screen a = scene.add(5), b = scene.add(8);
            scene.run(60, 10);
            for (Screen s : List.of(a, b)) assertTrue(s.paints.size() / 10.0 > 16, "遠くに " + far + " 枚: " + s.paints.size() / 10.0 + " 回/秒");
            for (Screen s : small) assertTrue(s.paints.size() >= 5, "遠くの画面: 10 秒に " + s.paints.size() + " 回");
            assertTrue(scene.most <= RepaintTurns.PER_FRAME, "1 フレームの枚数");
        }
    }

    /** 場面 C: 動く画面 4 枚。以前は 4 枚が同じフレームにそろって描き直した。 */
    @Test
    void fourMovingScreensShareTheWork() {
        for (int fps : new int[] {60, 120, 144}) {
            for (double distance : new double[] {3, 16, 48}) {
                int perSecond = distance < 48 ? 30 : 15;
                RepaintSequenceTest scene = new RepaintSequenceTest();
                for (int i = 0; i < 4; i++) scene.add(distance);
                scene.run(fps, 10);
                String at = distance + " ブロック・" + fps + " FPS: ";
                assertTrue(scene.most <= 2, at + "1 フレームに " + scene.most + " 枚描いた");
                for (Screen s : scene.screens) {
                    assertEquals(perSecond, s.paints.size() / 10.0, 1.5, at + "1 秒あたりの回数");
                    assertTrue(longestWait(s) <= Math.ceil((double) fps / perSecond) + 2, at + "描き直しが " + longestWait(s) + " フレーム空いた");
                }
            }
        }
    }

    /** 画面が増えても 1 フレームの仕事は増えず、どれも止まらない。 */
    @Test
    void manyScreensSlowDownTogether() {
        for (int i = 0; i < 20; i++) add(3);
        run(60, 10);
        assertEquals(2, most);
        for (Screen s : screens) assertEquals(6, s.paints.size() / 10.0, 0.2);
    }

    /** 場面 B: 止まった画面は 1 度だけ描く。混んでいるフレームでも列に並ばないので、動く画面の順番を取らない。 */
    @Test
    void stillScreensCostNothingAfterTheFirstPaint() {
        for (int i = 0; i < 24; i++) add(3).moving = i < 4;
        run(60, 1);
        int[] before = screens.stream().mapToInt(s -> s.paints.size()).toArray();
        run(60, 10);
        for (int i = 0; i < 4; i++) assertEquals(30, (screens.get(i).paints.size() - before[i]) / 10.0, 1);
        for (Screen s : screens.subList(4, 24)) assertEquals(1, s.paints.size());
    }

    /** 止まっていた画面の中身が変われば、いつ変わっても次のフレームに出る（描かなかった時刻から間を空けない）。 */
    @Test
    void aChangeOnAStillScreenIsShownAtOnce() {
        Screen s = add(3);
        s.moving = false;
        for (int gap = 60; gap < 70; gap++) {
            frames(60, gap);
            s.content++;
            int from = frame;
            frames(60, 1);
            assertEquals(from, s.paints.getLast());
        }
    }

    /** 照準が当たっている画面は、混んでいても待たない。ほかの画面も止まらない。 */
    @Test
    void theScreenInUseNeverWaits() {
        for (int i = 0; i < 20; i++) add(3);
        Screen used = screens.get(19);
        used.inUse = true;
        run(60, 10);
        assertEquals(30, used.paints.size() / 10.0, 1);
        assertTrue(longestWait(used) <= 3);
        assertTrue(most <= 3, "使っている 1 枚の分だけ増えてよい: " + most);
        for (Screen s : screens) assertTrue(s.paints.size() >= 40, "止まった画面がある: " + s.paints.size());
    }

    /** 細かくするために描画器を作り直したページは、待たずに出す（消えて見えない）。初めて出るページは順番を待つ。 */
    @Test
    void aRebuiltScreenIsShownAtOnce() {
        for (int i = 0; i < 20; i++) add(3);
        run(60, 1);
        Screen rebuilt = add(3), fresh = add(3);
        rebuilt.shownBefore = true;
        int from = frame;
        run(60, 1);
        assertEquals(from, rebuilt.paints.getFirst());
        assertTrue(fresh.paints.getFirst() > from && fresh.paints.getFirst() < from + 15, "初めて出るまで " + (fresh.paints.getFirst() - from));
    }

    /** 画面に平行な面（GUI・HUD）は、毎フレーム描いてよく、順番を待たない。 */
    @Test
    void screensInFrontOfThePlayerNeverAskForATurn() {
        Repaint r = Repaint.NEVER;
        for (int i = 0; i < 100; i++) {
            assertEquals(Repaint.Step.PAINT, r.next(i * 16.7, 0, i, false, false, false));
            r = r.after(i * 16.7, i, true);
        }
    }
}
