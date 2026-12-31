package com.nishiyu.enderframelib.devtools.tree;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * 木を、開いた枝だけ平らに並べたもの（EF13-12・EF13-16）。閉じた枝の中は入らない。
 *
 * @param rows  上からの行（{@link #MOST} まで）
 * @param open  開いている物（もう無くなった物は入らない）
 * @param total 閉じた枝の中も数えた、物の数
 * @param left  上限のために入れなかった行があるか
 * @param <K>   1 つの行が指す物
 */
public record Outline<K>(List<Row<K>> rows, Set<K> open, int total, boolean left) {
    /** 並べる行の上限。 */
    public static final int MOST = 5000;

    /** 行の中の、見た目 {@code look}（{@code panel.html} のクラスの名前）の字。 */
    public record Piece(String look, String text) {}

    /**
     * 行 1 つ。
     *
     * @param depth  段
     * @param pieces 出す字（左から）
     * @param parent 中に物があるか
     * @param open   中の物が、続く行に並んでいるか
     */
    public record Row<K>(K at, int depth, List<Piece> pieces, boolean parent, boolean open) {
        /** 等幅の字で並べたときの、およその字数（全角は 2 字）。 */
        public int columns() { return pieces.stream().mapToInt(each -> each.text.length() + (int) each.text.chars().filter(c -> c >= 0x1100).count()).sum(); }

        public String text() {
            StringBuilder all = new StringBuilder();
            for (Piece each : pieces) all.append(each.text);
            return all.toString();
        }
    }

    /** 木の読み方。 */
    public interface Shape<K, N> {
        K key(N node);

        List<N> inside(N node);

        List<Piece> pieces(N node);
    }

    public static <K> Outline<K> empty() { return new Outline<>(List.of(), Set.of(), 0, false); }

    /**
     * メモリの中の木を並べる。
     *
     * @param open   開いておく物（null なら、{@code first} が真の物）
     * @param reveal この物の行が出るように、外の物を開く
     */
    public static <K, N> Outline<K> of(List<N> roots, Shape<K, N> shape, @Nullable Set<K> open, BiPredicate<N, Integer> first, @Nullable K reveal) {
        Walk<K, N> walk = new Walk<>(shape, first, new HashSet<>());
        if (reveal != null) for (N root : roots) walk.way(root, reveal);
        for (N root : roots) walk.add(root, 0, open, true);
        return new Outline<>(List.copyOf(walk.rows), Set.copyOf(walk.kept), walk.total, walk.left);
    }

    private static final class Walk<K, N> {
        private final Shape<K, N> shape;
        private final BiPredicate<N, Integer> first;
        private final Set<K> way;
        private final List<Row<K>> rows = new ArrayList<>();
        private final Set<K> kept = new HashSet<>();
        private int total;
        private boolean left;

        Walk(Shape<K, N> shape, BiPredicate<N, Integer> first, Set<K> way) {
            this.shape = shape;
            this.first = first;
            this.way = way;
        }

        /** {@code to} の外にある物を覚える。{@code at} の中に（か {@code at} が）{@code to} なら真。 */
        boolean way(N at, K to) {
            K key = shape.key(at);
            if (key.equals(to)) return true;
            for (N each : shape.inside(at)) {
                if (!way(each, to)) continue;
                way.add(key);
                return true;
            }
            return false;
        }

        void add(N at, int depth, @Nullable Set<K> open, boolean shown) {
            total++;
            K key = shape.key(at);
            List<N> inside = shape.inside(at);
            boolean opened = !inside.isEmpty() && (way.contains(key) || (open == null ? first.test(at, depth) : open.contains(key)));
            if (shown && rows.size() == MOST) left = true;
            else if (shown) rows.add(new Row<>(key, depth, shape.pieces(at), !inside.isEmpty(), opened));
            if (opened) kept.add(key);
            for (N each : inside) add(each, depth + 1, open, shown && opened && !left);
        }
    }

    /** 物 {@code at} の行の番号（出ていなければ −1）。 */
    public int indexOf(@Nullable Object at) {
        for (int i = 0; at != null && i < rows.size(); i++) if (rows.get(i).at.equals(at)) return i;
        return -1;
    }
}
