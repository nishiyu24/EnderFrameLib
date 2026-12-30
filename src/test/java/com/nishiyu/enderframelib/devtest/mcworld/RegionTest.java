package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 近くのまとまりと遠くのまとまりの入れ替え（{@link Region}）。 */
class RegionTest {
    private static final long LATER = Long.MAX_VALUE / 2;
    private static final double AWAY = 100, HERE = 0;

    private final Region far = new Region(0, 0, 0);
    private final Region a = near(0, 0, 0), b = near(1, 0, 0);

    private Region near(int x, int y, int z) {
        Region r = new Region(x, y, z, far);
        r.visible = true;
        far.look(); // 見通しは、入れ替えより先に決まる
        return r;
    }

    /** 頼んだ形が場面に届いたことにする。 */
    private static void arrive(Region r) {
        r.inside(true);
        r.dirty = r.busy = false;
        r.bake = 0;
    }

    private void join() {
        far.turn(AWAY, LATER);
        far.look();
        arrive(far);
        far.turn(AWAY, LATER);
    }

    /** 遠ざかると、遠くの形が届くまで近くの形を見せ、届いたら入れ替える。どの時点でも、見せるのは片方だけ。 */
    @Test
    void joinsOnlyWhenTheJoinedShapeHasArrived() {
        arrive(a);
        arrive(b);
        assertTrue(far.turn(AWAY, LATER));
        far.look();
        assertTrue(far.active() && a.active() && b.active());
        assertTrue(a.current() && !far.current());
        assertFalse(far.turn(AWAY, LATER), "まだ届いていない");
        arrive(far);
        assertTrue(far.turn(AWAY, LATER));
        assertTrue(far.current() && !a.current() && !b.current());
        assertFalse(a.active() || b.active());
    }

    /** 近づくと、見える近くの形が全て届くまで、遠くの形を見せる。見えない形は待たない。 */
    @Test
    void splitsOnlyWhenEveryVisiblePartHasArrived() {
        join();
        near(0, 1, 0).visible = false;
        assertTrue(far.turn(HERE, LATER));
        arrive(a);
        assertFalse(far.turn(HERE, LATER), "b がまだ");
        assertTrue(far.current());
        arrive(b);
        assertTrue(far.turn(HERE, LATER));
        assertTrue(a.current() && b.current() && !far.current() && !far.active());
    }

    /** 手元の変化は、列で待っている急がない当て直しを待たずに頼む。その結果は、後で届いても使わない（EF9-11）。 */
    @Test
    void aNearChangeDoesNotWaitForWorkThatIsNotUrgent() {
        a.change();
        Region.Fill slow = a.ask(null);
        assertFalse(slow.urgent());
        assertFalse(a.hurry(LATER), "手元の変化ではない");
        a.dirty = false;

        a.urgent = true;
        a.change();
        assertTrue(a.hurry(System.nanoTime()), "列で待つ仕事が終わるのを待っている");
        assertNotEquals(slow.epoch(), a.epoch);
        a.dirty = false;
        Region.Fill quick = a.ask(null);
        assertTrue(quick.urgent());
        assertEquals(a.epoch, quick.epoch());

        a.urgent = true;
        a.change();
        assertFalse(a.hurry(LATER), "急いで頼んだ物を捨てると、変わり続ける間はいつまでも出ない");
        assertEquals(a.epoch, quick.epoch());
    }

    /** 間の距離では、今のまま。 */
    @Test
    void keepsTheRoleBetweenTheTwoDistances() {
        assertFalse(far.turn(30, LATER));
        assertFalse(far.active());
        join();
        assertFalse(far.turn(30, LATER));
        assertTrue(far.current());
    }

    /** 見通せないものは遠くの形に入れず、見えるようになったら作り直す。 */
    @Test
    void leavesOutWhatCannotBeSeenUntilItIsSeen() {
        b.visible = false;
        far.look();
        SectionMesh one = new SectionMesh(new SectionMesh.Quads[Layer.GROUPS], null, new int[0]);
        a.parts[3] = b.parts[3] = one;
        join();
        assertSame(one, far.inside(false)[3]);
        assertNull(far.inside(false)[8 + 3]);
        b.visible = true;
        far.look();
        assertTrue(far.dirty);
        assertSame(one, far.inside(true)[8 + 3]);
    }

    /** 外した後に届いた結果は、回数の違いで見分けられる。 */
    @Test
    void forgetsWhatWasAskedBeforeItWasTakenAway() {
        a.busy = true;
        int asked = a.epoch;
        a.reset();
        assertFalse(a.busy);
        assertEquals(-1, a.bake);
        assertNotEquals(asked, a.epoch);
    }

    /** 区画の位置は、近くは 2×2×2、遠くは子の順の 4×4×4 に重なりなく並ぶ。 */
    @Test
    void placesEverySectionOnce() {
        var places = new java.util.HashSet<java.util.List<Integer>>();
        for (int i = 0; i < 64; i++) places.add(java.util.List.of(Region.offset(i, 0), Region.offset(i, 1), Region.offset(i, 2)));
        assertEquals(64, places.size());
        int slot = Region.slot(1, 0, 1) * 8 + Region.slot(0, 1, 1);
        assertEquals(java.util.List.of(32, 16, 48), java.util.List.of(Region.offset(slot, 0), Region.offset(slot, 1), Region.offset(slot, 2)));
    }

    /** 箱までの距離。 */
    @Test
    void measuresTheGapToTheBox() {
        assertEquals(0, a.gap(5, 5, 5));
        assertEquals(10, a.gap(42, 5, 5), 1e-9);
        assertEquals(5, a.gap(-3, -4, 5), 1e-9);
        assertEquals(0, far.gap(42, 5, 5));
    }
}
