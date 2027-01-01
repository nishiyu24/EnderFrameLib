package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.WebActionReceiver;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.server.state.PlacedScreens;
import com.nishiyu.enderframelib.server.state.ScreenReach;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiAccess;
import com.nishiyu.enderframelib.server.state.UiIds;
import com.nishiyu.enderframelib.server.state.UiProviders;
import com.nishiyu.enderframelib.server.state.UiWatchers;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * クライアントから届いた、UI の頼みと操作（EF8-2）。届く値は全て「検証前の入力」で、ここが {@link UiAccess} で確かめてから配る。
 * 回数の上限は {@link ServerPayloadHandler} が先に見る。
 */
public final class UiRequests {

    private static final int MAX_ELEMENT_ID_LENGTH = 64;
    /** handler ではなく、メニュー・ブロック・提供元へ渡す値の長さの上限。 */
    private static final int MAX_VALUE_LENGTH = 4096;

    private UiRequests() {}

    /**
     * 映そうとしている UI のページを渡す。見せてよいと分かってから、作り直しと閲覧者への登録をする（I-7）。サーバーが出したホログラムのページは、
     * 出したとき・ログインしたときと同じに、サーバーが見せる（作り直されたページには、招いた人が残っていない）。
     */
    public static void request(ServerPlayer player, String id) {
        boolean hologram = HologramRegistry.isShownTo(player, id) && UiAccess.mayShow(player, id, true);
        UIStateImpl state = hologram || UiAccess.mayRequest(player, id) ? UiOpener.findOrRestore(player, id) : null;
        if (state != null && state.hasPage() && hologram) state.show(player, UiPlacement.CONTENT);
        else if (state != null && UiAccess.mayRequest(player, id)) state.answer(player); // 戻したページを渡してよいかは、戻すまで分からない
        else EnderFrameLib.LOGGER.debug("UI の要求に応えません: {}", id);
    }

    /**
     * ページの動作を配る。{@code UIState.onAction} の handler があればそれだけが受け、無ければ、開いているメニュー・画面のブロック・提供元の順に渡す。
     *
     * @return 受け付けたら true（形が違う・見せてよい人でない・ページに無い動作は false）
     */
    public static boolean act(ServerPlayer player, UiActionC2SPacket packet) {
        if (player == null || player.hasDisconnected()) return false;
        String id = packet.instanceId();
        if (!UiIds.isValidAction(packet.action())) {
            EnderFrameLib.LOGGER.debug("動作の名前の形が不正です: {}", packet.action());
            return false;
        }
        CompoundTag payload = payload(packet);
        // UI を持たない画面（メニューにだけ結びついた下流の画面）には、守る対象が無い。開いているメニューの stillValid が唯一の検査
        if (id.isEmpty()) return isShort(packet) && toMenu(player, packet, payload);

        // 登録簿に無いページは、戻してからもう一度確かめる（戻さずに提供元へ渡すと、見せていない人の操作が届く）
        UIStateImpl known = UIStateManager.find(id);
        boolean allowed = UiAccess.mayAct(player, id);
        UIStateImpl state = allowed && known == null ? UiOpener.findOrRestore(player, id) : known;
        if (!allowed || state != known && !UiAccess.mayAct(player, id)) {
            EnderFrameLib.LOGGER.debug("操作を拒否しました: ui={} action={}", id, packet.action());
            return false;
        }
        if (state != null) {
            if (!state.declares(packet.action())) return false;
            state.join(player);
            if (!UiWatchers.allow(state, player, packet.action(), payload)) return true;
            if (state.handles(packet.action())) {
                deliver(packet, () -> state.dispatchAction(packet.action(), player, payload));
                return true;
            }
        }
        if (!isShort(packet)) return false;
        toMenu(player, packet, payload);
        toBlock(player, packet, payload);
        deliver(packet, () -> UiProviders.act(player, id, packet.action(), packet.value(), payload));
        return true;
    }

    /** 受け手に渡す表。 */
    private static CompoundTag payload(UiActionC2SPacket packet) {
        CompoundTag payload = new CompoundTag();
        payload.putString("SessionId", packet.instanceId());
        payload.putString("ElementId", packet.elementId());
        payload.putString("EventName", packet.eventName());
        payload.putString("Value", packet.value());
        return payload;
    }

    private static boolean isShort(UiActionC2SPacket packet) {
        if (packet.elementId().length() <= MAX_ELEMENT_ID_LENGTH && packet.value().length() <= MAX_VALUE_LENGTH) return true;
        EnderFrameLib.LOGGER.debug("操作の値が長すぎます ({} 文字): ui={}", packet.value().length(), packet.instanceId());
        return false;
    }

    private static boolean toMenu(ServerPlayer player, UiActionC2SPacket packet, CompoundTag payload) {
        if (!(player.containerMenu instanceof WebActionReceiver menu) || !player.containerMenu.stillValid(player)) return false;
        deliver(packet, () -> menu.onWebServerAction(player, packet.action(), packet.value(), payload));
        return true;
    }

    /**
     * UI を映している画面（{@code block:} の ID ならそのブロック）へ渡す。手の届く画面だけで、同じ UI の画面が複数あれば最も近いもの。離れた
     * 場所で開いた人の操作は渡さない。
     */
    private static void toBlock(ServerPlayer player, UiActionC2SPacket packet, CompoundTag payload) {
        BlockEntity be;
        if (UiIds.isBlock(packet.instanceId())) {
            BlockPos pos = UiIds.blockPosIn(player.level(), packet.instanceId());
            be = pos != null && ScreenReach.within(player, player.level(), pos, ScreenReach.interact()) ? player.level().getBlockEntity(pos) : null;
        } else {
            be = PlacedScreens.nearest(player, packet.instanceId(), ScreenReach.interact());
        }
        if (be instanceof WebActionReceiver receiver) deliver(packet, () -> receiver.onWebServerAction(player, packet.action(), packet.value(), payload));
    }

    /** 受け手（MOD のコード）の失敗で、ほかの受け手とサーバーを止めない。 */
    private static void deliver(UiActionC2SPacket packet, Runnable receiver) {
        try {
            receiver.run();
        } catch (Exception e) {
            EnderFrameLib.LOGGER.error("[EnderFrameLib] the action '{}' of UI '{}' failed", packet.action(), packet.instanceId(), e);
            UIStateImpl state = UIStateManager.find(packet.instanceId());
            if (state != null) state.problems().failed(packet.action(), e);
        }
    }
}
