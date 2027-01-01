package com.nishiyu.enderframelib.server.state;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * だれに UI を見せ、だれの操作を受けるか（EF8-2。検査はここ 1 か所）。ID はクライアントが自由に書けるので、要求と操作は必ずここを通す。
 *
 * <ul>
 *   <li>共通: ID の形・接続・本人専用の UI の持ち主・提供元の許可（{@code UiProvider#allowsPlayer}）。</li>
 *   <li>テンプレートの状態: サーバーが見せた人（閲覧者）だけ。ID を言い当てても見られない。</li>
 *   <li>HTML のページ: サーバーが見せた人（サーバーが出したホログラムのページなら、そのディメンションにいる人）。ワールドの画面に映っている
 *       ものは、その画面が見える人（{@link ScreenReach#canView}。操作は手の届く人）も。{@code block:} の ID は場所そのものなので、見せた人にも
 *       それを求める。どこにも映っていないページを、ID を知っているだけの人に渡すのは、作り手が公開と書いたもの（{@code UIState#setPublic}）だけ
 *       （EF1-15）。</li>
 * </ul>
 *
 * <p>登録簿に無い ID には、守るページが無い（クライアントだけの画面の操作もある）。提供元や保存から戻したら、戻したページでもう一度聞く
 * （{@code UiRequests} がそうする）。</p>
 */
public final class UiAccess {

    private UiAccess() {}

    /** クライアントの要求で、{@code player} に見せてよいか。 */
    public static boolean mayRequest(ServerPlayer player, String id) {
        return isThere(player, id, UIStateManager.find(id), false);
    }

    /** ページ {@code id} の画像を {@code player} に渡してよいか（EF11-5）。サーバーが送ったページを、今見ている人だけ。 */
    public static boolean mayHaveImages(ServerPlayer player, String id) {
        UIStateImpl state = UIStateManager.find(id);
        return state != null && state.hasPage() && state.isViewer(player) && isThere(player, id, state, false);
    }

    /** {@code player} の操作を受けてよいか（持ち主のブロックの距離と {@code setAccessValidator} の検査を含む）。 */
    public static boolean mayAct(ServerPlayer player, String id) {
        UIStateImpl state = UIStateManager.find(id);
        return isThere(player, id, state, true) && (state == null || state.canAct(player));
    }

    /** サーバーの側（API・コマンド）が決めて見せるとき。場所は {@code block:} の HTML のページ（{@code page}）だけに求める。 */
    public static boolean mayShow(ServerPlayer player, String id, boolean page) {
        return isAllowed(player, id, UIStateManager.find(id)) && (!page || !UiIds.isBlock(id) || isAtBlock(player, id, false));
    }

    /** {@code id} のページを見てよい（{@code act} なら操作してよい）人か。 */
    private static boolean isThere(ServerPlayer player, String id, @Nullable UIStateImpl state, boolean act) {
        if (!isAllowed(player, id, state)) return false;
        if (state != null && !state.hasPage()) return state.isViewer(player);
        if (state != null && state.isInvited(player) && !UiIds.isBlock(id)) return true;
        // 片付けた・起動し直した後のページは登録簿に無いが、見せれば読み直すので、場所の条件は同じ
        if (UiIds.isBlock(id) || PlacedScreens.isPlaced(id)) return isNear(player, id, act);
        if (state == null || state.isPublic()) return true;
        state.refusedStranger();
        return false;
    }

    /** {@code id} を映しているワールドの画面の、見える所（{@code act} なら手の届く所）にいるか。 */
    static boolean isNear(ServerPlayer player, String id, boolean act) {
        if (UiIds.isBlock(id)) return isAtBlock(player, id, act);
        return act ? PlacedScreens.nearest(player, id, ScreenReach.interact()) != null : PlacedScreens.canView(player, id);
    }

    private static boolean isAtBlock(ServerPlayer player, String id, boolean act) {
        BlockPos pos = UiIds.blockPosIn(player.level(), id);
        return pos != null && (act ? ScreenReach.within(player, player.level(), pos, ScreenReach.interact()) : ScreenReach.canView(player, player.level(), pos));
    }

    /** 場所に依らない条件（EF1-11。入口ごとに聞かず、ここだけで聞く）。 */
    private static boolean isAllowed(ServerPlayer player, String id, @Nullable UIStateImpl state) {
        if (player == null || player.hasDisconnected()) return false;
        if (state == null && !UiIds.isValid(id)) return false; // 登録簿に在る ID は、サーバーが決めた
        return (state == null || state.belongsTo(player)) && UiProviders.allow(player, id);
    }
}
