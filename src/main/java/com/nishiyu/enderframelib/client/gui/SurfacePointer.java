package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SurfaceHit;
import java.util.Arrays;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * ワールドに貼った面を照準で指す 1 つのポインター（EF5-1）: 1 tick ごとの照準の点と、攻撃・使用のキーの押下から、ページへのホバー・押下・ドラッグ・解放を
 * 決める。Minecraft には触らない（点とキーを渡すのは {@link WorldSurfaceInput}）。
 *
 * <p>面では攻撃も使用も、同じ左ボタンの押下にする（画面の中では、右ボタンは右ボタンのまま）。押している間は、照準がページの外へ出ても同じページを押している
 * ままにし（窓の中のブラウザーと同じ）、外で離せば {@code click} にならない。</p>
 */
final class SurfacePointer {
    /** 離した後、文字の欄にフォーカスが移ったかを見る tick の数（押下は論理の側が処理するので、確定したフレームに出るまで待つ）。 */
    private static final int EDIT_CHECK_TICKS = 5;
    private static final int LEFT = 0;

    /**
     * 1 つのキーの 1 tick の分。
     *
     * @param clicks  前の tick から押された回数
     * @param down    今押しているか
     * @param repeats 押し続けたときの繰り返しも回数に入るか（キーボードのキー。マウスのボタンには無い）
     */
    record Key(int clicks, boolean down, boolean repeats) {}

    /** 文字の欄を押して離したとき、その点を渡す（書くための画面を開く）。 */
    private final Consumer<SurfaceHit> edit;
    /** ポインターが乗っているページ（無ければ null）。 */
    private @Nullable String over;
    /** 押している点と、押しているキーの番号（押していなければ −1）。 */
    private @Nullable SurfaceHit held;
    private int holder = -1;
    private final boolean[] wasDown = new boolean[2];
    private @Nullable SurfaceHit released;
    private int editTicks;

    SurfacePointer(Consumer<SurfaceHit> edit) {
        this.edit = edit;
    }

    /** ページで押したキーを、まだ離していないか。離すまで、そのキーはワールドに効かない（ページが閉じても）。 */
    boolean holding() { return holder >= 0; }

    /** 押している点（押していなければ null）。 */
    @Nullable SurfaceHit held() { return held; }

    /**
     * 1 tick 進める。
     *
     * @param aim  照準の先のページの点（無ければ null）
     * @param drag 押しているページの、今の照準の点（ページの外の点でもよい。分からなければ null）
     * @return 新しく押したか
     */
    boolean tick(@Nullable SurfaceHit aim, @Nullable SurfaceHit drag, Key... keys) {
        int[] presses = new int[keys.length];
        for (int i = 0; i < keys.length; i++) {
            presses[i] = !keys[i].repeats ? keys[i].clicks : wasDown[i] ? 0 : Math.min(keys[i].clicks, 1);
            wasDown[i] = keys[i].down;
        }
        if (holding()) {
            if (!keys[holder].down || presses[holder] > 0) release(drag); // 離してすぐ押し直した（1 tick より速い）ときも、いったん離す
            else if (drag != null) ClientScreenInteractionManager.handleDrag(drag.sessionId(), drag.pixelX(), drag.pixelY());
        } else if (editing()) {
            return false;
        }
        if (holding()) return false;
        point(aim);
        boolean pressed = false;
        for (int i = 0; aim != null && i < keys.length && !holding(); i++) {
            for (int left = presses[i]; left > 0; left--) {
                press(aim, i);
                pressed = true;
                if (left > 1 || !keys[i].down) release(aim);
            }
        }
        return pressed;
    }

    /** 離したページの文字の欄にフォーカスがあれば、書く画面を開く。 */
    private boolean editing() {
        if (editTicks == 0 || released == null) return false;
        editTicks--;
        SessionContext page = ClientWebManager.getSession(released.sessionId());
        if (page == null || !page.frame().editing()) return false;
        editTicks = 0;
        edit.accept(released);
        return true;
    }

    private void point(@Nullable SurfaceHit aim) {
        String id = aim != null ? aim.sessionId() : null;
        if (over != null && !over.equals(id)) ClientScreenInteractionManager.handleLeave(over);
        over = id;
        if (aim != null) ClientScreenInteractionManager.handleHover(id, aim.pixelX(), aim.pixelY());
    }

    private void press(SurfaceHit at, int key) {
        ClientScreenInteractionManager.handleClick(at.sessionId(), at.pixelX(), at.pixelY(), LEFT);
        held = at;
        holder = key;
    }

    /** {@code at} で離す。null ならページの外で離す（何も押したことにしない）。 */
    private void release(@Nullable SurfaceHit at) {
        if (held != null) ClientScreenInteractionManager.handleRelease(held.sessionId(), at != null ? at.pixelX() : -1, at != null ? at.pixelY() : -1, LEFT);
        released = at;
        editTicks = at != null ? EDIT_CHECK_TICKS : 0;
        held = null;
        holder = -1;
    }

    /** 画面が開いたなどで、照準の入力が途切れた: 押していたらページの外で離す。今押しているキーの繰り返しは、押下に数えない。 */
    void interrupt() {
        if (holding()) release(null);
        editTicks = 0;
        Arrays.fill(wasDown, true);
    }

    /**
     * ページの点 {@code at} でホイールを回す。ページの物なら true（端に着いた一覧の上でも）、ページに受けるものが無ければ false。
     * Minecraft は、細かい量（タッチパッド）を 1 目盛り溜まるごとに 1 回だけ、最後の量を添えて知らせるので、1 目盛りに直す。
     */
    static boolean wheel(SurfaceHit at, double dx, double dy) {
        SessionContext page = ClientWebManager.getSession(at.sessionId());
        double most = Math.max(Math.abs(dx), Math.abs(dy));
        if (page == null || most == 0) return false;
        double scale = most < 1 ? 1 / most : 1;
        return page.input().wheel(at.pixelX(), at.pixelY(), dx * scale, dy * scale) || page.input().takesWheel(at.pixelX(), at.pixelY(), dx, dy);
    }
}
