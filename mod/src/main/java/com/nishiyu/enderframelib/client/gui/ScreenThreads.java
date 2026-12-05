package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.ClientDomEventDispatcher;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import com.nishiyu.enderframelib.core.paint.scene.DrawOps;
import com.nishiyu.enderframelib.core.paint.scene.SceneHit;

import java.util.function.BiConsumer;

/**
 * 画面の入力を論理のスレッドで振り分けるときの、Minecraft のスレッドとの境目（M3f-9b。計画書 §1.18 決定 CE）。画面が渡す受け皿（値の変化・
 * アクション・ドロップ）は Minecraft のスレッドへ戻して呼び、論理のスレッドがすぐ答えられないときの入力の答えは確定したフレームから出す。
 */
final class ScreenThreads {
    private ScreenThreads() {}

    /** 受け皿を Minecraft のスレッドで呼ぶ形に包む（null は null のまま）。 */
    static BiConsumer<String, String> toGame(BiConsumer<String, String> cb) {
        return cb == null ? null : (a, b) -> ClientLogicThreads.toGame(() -> cb.accept(a, b));
    }

    static ClientDomEventDispatcher.TriActionCallback toGame(ClientDomEventDispatcher.TriActionCallback cb) {
        return cb == null ? null : (action, hit, button) -> ClientLogicThreads.toGame(() -> cb.onAction(action, hit, button));
    }

    static WebDragDropController.DropCallback toGame(WebDragDropController.DropCallback cb) {
        return cb == null ? null : (dragged, target, action) -> ClientLogicThreads.toGame(() -> cb.onDrop(dragged, target, action));
    }

    /** 確定したフレームで、点の下に対話する要素（イベントの受け手・入力の部品）があるか（押下を画面が消費するかの答え）。 */
    static boolean overInteractive(SessionContext session, double x, double y) {
        SessionFrame f = session.frame();
        SceneHit hit = f != null ? f.hit(x, y) : null;
        return hit != null && hit.layer() != null && (hit.layer().values().interactive() || hit.layer().values().hasEventHandlers());
    }

    /** 確定したフレームで、点の下に要素があるか（ドラッグ・ホイールを画面が消費するかの答え）。 */
    static boolean over(SessionContext session, double x, double y) {
        SessionFrame f = session.frame();
        return f != null && f.hit(x, y) != null;
    }

    /** 確定したフレームで、欄を編集中か・一覧が開いているか（キーと文字を画面が消費するかの答え）。 */
    static boolean editing(SessionContext session) {
        SessionFrame f = session.frame();
        return f != null && f.caret() != DrawOps.EMPTY;
    }

    /** 確定したフレームの、ID が {@code id} の要素の {@code value}（論理のスレッドがすぐ答えられないときの値の答え）。 */
    static String valueFromFrame(SessionContext session, String id, String def) {
        SessionFrame f = session.frame();
        var loc = f != null ? f.locate(id) : null;
        return loc != null && loc.layer() != null ? loc.layer().values().attr("value", def) : def;
    }
}
