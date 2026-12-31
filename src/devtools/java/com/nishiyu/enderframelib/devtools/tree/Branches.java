package com.nishiyu.enderframelib.devtools.tree;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** 使う人が開け閉めし、選ぶ木（EF13-16）。どの木も、行の押し方と矢印のキーは同じ。Minecraft のスレッドだけ。 */
public final class Branches<K> {
    private Outline<K> outline = Outline.empty();
    /** 開いてある物（初めて読むまで null）と、使う人が開け閉めした回数。 */
    private @Nullable Set<K> open;
    private int folds;
    private @Nullable K chosen;
    /** この物の行が見えるように、次に読むときに開いて送る。 */
    private @Nullable K reveal;
    private boolean changed = true;
    private int to = -1;

    public Outline<K> outline() { return outline; }

    public @Nullable Set<K> open() { return open == null ? null : Set.copyOf(open); }

    public int folds() { return folds; }

    public @Nullable K chosen() { return chosen; }

    /** 使う人が触ったので、木を読み直すか（1 度だけ真）。 */
    public boolean takeChange() {
        boolean was = changed;
        changed = false;
        return was;
    }

    /** 見せたい物（1 度だけ返す）。 */
    public @Nullable K takeReveal() {
        K was = reveal;
        reveal = null;
        return was;
    }

    /** 見える所まで送る行（1 度だけ返す。送らないなら −1）。 */
    public int takeScroll() {
        int was = to;
        to = -1;
        return was;
    }

    /**
     * 読んだ木。
     *
     * @param foldsThen 頼んだときの {@link #folds}（読む間に使う人が触っていたら、開き方は触った後のまま）
     * @param shown     見せたかった物
     */
    public void read(Outline<K> got, int foldsThen, @Nullable K shown) {
        outline = got;
        if (open == null || folds == foldsThen) open = new HashSet<>(got.open());
        if (shown != null) to = got.indexOf(shown);
    }

    /** 前の木を忘れる（別の物を見る。初めの開き方に戻す）。 */
    public void forget() {
        outline = Outline.empty();
        open = null;
        chosen = null;
        reveal = null;
        changed = true;
        to = -1;
    }

    /** 開き方だけを忘れる。 */
    public void forgetOpen() { open = null; }

    public void choose(@Nullable K at) { chosen = at; }

    /** 選び、その行が見えるようにする。 */
    public void show(K at) {
        chosen = at;
        reveal = at;
        changed = true;
    }

    /** 行を押した。 */
    public void press(Outline.Row<K> row, boolean fold) {
        if (row.parent() && (fold || row.at().equals(chosen))) fold(row);
        if (!fold) chosen = row.at();
    }

    private void fold(Outline.Row<K> row) {
        if (open == null) return;
        folds++;
        if (!open.remove(row.at())) open.add(row.at());
        changed = true;
    }

    /** 木を押した後の矢印のキー。使ったら true。 */
    public boolean key(int code) {
        int at = outline.indexOf(chosen);
        if (at < 0) return false;
        List<Outline.Row<K>> rows = outline.rows();
        Outline.Row<K> row = rows.get(at);
        switch (code) {
            case GLFW.GLFW_KEY_UP -> moveTo(at - 1);
            case GLFW.GLFW_KEY_DOWN -> moveTo(at + 1);
            case GLFW.GLFW_KEY_RIGHT -> {
                if (row.parent() && !row.open()) fold(row);
                else if (row.parent()) moveTo(at + 1);
            }
            case GLFW.GLFW_KEY_LEFT -> {
                if (row.open()) {
                    fold(row);
                    return true;
                }
                int up = at - 1;
                while (up >= 0 && rows.get(up).depth() >= row.depth()) up--;
                moveTo(up);
            }
            default -> { return false; }
        }
        return true;
    }

    private void moveTo(int row) {
        if (row < 0 || row >= outline.rows().size()) return;
        chosen = outline.rows().get(row).at();
        to = row;
    }
}
