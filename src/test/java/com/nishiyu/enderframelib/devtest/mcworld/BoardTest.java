package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

class BoardTest {
    /** 子の並びと、触った回数を覚える、ページの代わり。 */
    private static final class Page implements Board.Nodes<Mark[]> {
        final List<Mark[]> children = new ArrayList<>();
        int made, changed, dropped;

        @Override
        public Mark[] make(Mark mark) {
            made++;
            return new Mark[] {mark};
        }

        @Override
        public void change(Mark[] node, Mark was, Mark now) {
            assertEquals(was, node[0]);
            assertEquals(was.tag(), now.tag());
            changed++;
            node[0] = now;
        }

        @Override public void put(Mark[] node, @Nullable Mark[] before) { children.add(before == null ? children.size() : children.indexOf(before), node); }

        @Override
        public void drop(Mark[] node) {
            dropped++;
            children.remove(node);
        }

        List<Mark> shown() { return children.stream().map(n -> n[0]).toList(); }

        String work() { return made + " " + changed + " " + dropped; }
    }

    private static Mark fill(int n) { return new Mark.Fill(new Mark.Box(n, 0, 1, 1), n, n, Mark.Mix.OVER); }

    private static Mark text(String t) { return new Mark.Text(new Mark.Box(0, 0, 9, 9), t, Mark.Text.PLAIN, -1, 0, null); }

    @Test
    void 変わった所だけを触る() {
        Page page = new Page();
        Board<Mark[]> board = new Board<>(page);
        board.show(List.of(fill(1), text("a"), fill(2), fill(3)));
        assertEquals("4 0 0", page.work());
        board.show(List.of(fill(1), text("a"), fill(2), fill(3)));
        assertEquals("4 0 0", page.work());
        board.show(List.of(fill(1), text("b"), fill(2), fill(3)));
        assertEquals("4 1 0", page.work());
        board.show(List.of(fill(1), text("b"), fill(9), fill(2), fill(3)));
        assertEquals("5 1 0", page.work(), "間に 1 つ足す");
        board.show(List.of(fill(1), text("b"), fill(2), fill(3)));
        assertEquals("5 1 1", page.work(), "間の 1 つを消す");
        assertEquals(4, board.size());
        board.show(List.of());
        assertEquals(List.of(), page.shown());
    }

    @Test
    void どんな並びからどんな並びへも同じになる() {
        Random r = new Random(7);
        Page page = new Page();
        Board<Mark[]> board = new Board<>(page);
        for (int i = 0; i < 2000; i++) {
            List<Mark> next = new ArrayList<>();
            for (int n = r.nextInt(12); n > 0; n--) next.add(r.nextBoolean() ? fill(r.nextInt(4)) : text("t" + r.nextInt(4)));
            board.show(next);
            assertEquals(next, page.shown());
        }
    }
}
