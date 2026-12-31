package com.nishiyu.enderframelib.devtools.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

/** パネルのどの木にも使う、並べ方と、開け閉め・選び方（EF13-16）。 */
class BranchesTest {
    private record Node(String name, List<Node> inside) {}

    private static Node node(String name, Node... inside) { return new Node(name, List.of(inside)); }

    private static final Outline.Shape<String, Node> SHAPE = new Outline.Shape<>() {
        @Override public String key(Node node) { return node.name; }

        @Override public List<Node> inside(Node node) { return node.inside; }

        @Override public List<Outline.Piece> pieces(Node node) { return List.of(new Outline.Piece("t", node.name)); }
    };
    private static final List<Node> TREE = List.of(node("a", node("b", node("c")), node("d")), node("e"));

    private final Branches<String> tree = new Branches<>();

    private void read() {
        String to = tree.takeReveal();
        tree.read(Outline.of(TREE, SHAPE, tree.open(), (n, depth) -> depth < 1, to), tree.folds(), to);
    }

    private String rows() { return String.join(" ", tree.outline().rows().stream().map(r -> r.depth() + r.text() + (r.open() ? "-" : r.parent() ? "+" : "")).toList()); }

    private void press(int row, boolean fold) { tree.press(tree.outline().rows().get(row), fold); }

    @Test
    @DisplayName("初めの開き方、開け閉め、見せたい物までの道。数は、閉じた枝の中も数える")
    void opensAndCloses() {
        read();
        assertEquals("0a- 1b+ 1d 0e", rows());
        assertEquals(5, tree.outline().total());
        press(1, true);
        assertTrue(tree.takeChange());
        assertFalse(tree.takeChange());
        read();
        assertEquals("0a- 1b- 2c 1d 0e", rows());
        press(0, true);
        read();
        assertEquals("0a+ 0e", rows());
        tree.show("c");
        read();
        assertEquals("0a- 1b- 2c 1d 0e", rows());
        assertEquals(2, tree.takeScroll());
        assertEquals(-1, tree.takeScroll());
        assertEquals("c", tree.chosen());
    }

    @Test
    @DisplayName("行を押すと選び、選んだ行をもう一度押すと開け閉めする。矢印のキーで動ける")
    void choosesAndMoves() {
        read();
        assertFalse(tree.key(GLFW.GLFW_KEY_DOWN), "まだ選んでいない");
        press(1, false);
        assertEquals("b", tree.chosen());
        read();
        assertEquals("0a- 1b+ 1d 0e", rows());
        press(1, false);
        read();
        assertEquals("0a- 1b- 2c 1d 0e", rows());
        assertTrue(tree.key(GLFW.GLFW_KEY_RIGHT));
        assertEquals("c", tree.chosen());
        assertTrue(tree.key(GLFW.GLFW_KEY_LEFT));
        assertEquals("b", tree.chosen(), "外の物へ");
        assertTrue(tree.key(GLFW.GLFW_KEY_LEFT));
        read();
        assertEquals("0a- 1b+ 1d 0e", rows());
        assertFalse(tree.key(GLFW.GLFW_KEY_A));
    }

    @Test
    @DisplayName("読む間に開け閉めしたら、その開き方が残る")
    void keepsWhatWasFoldedWhileReading() {
        read();
        int before = tree.folds();
        Outline<String> late = Outline.of(TREE, SHAPE, tree.open(), (n, depth) -> depth < 1, null);
        press(0, true);
        tree.read(late, before, null);
        read();
        assertEquals("0a+ 0e", rows());
    }

    @Test
    @DisplayName("行の数には上限があり、残りがあることが分かる")
    void stopsAtTheMost() {
        List<Node> many = new ArrayList<>(Collections.nCopies(Outline.MOST + 3, node("x")));
        Outline<String> outline = Outline.of(many, SHAPE, null, (n, depth) -> true, null);
        assertEquals(Outline.MOST, outline.rows().size());
        assertTrue(outline.left());
        assertEquals(Outline.MOST + 3, outline.total());
    }
}
