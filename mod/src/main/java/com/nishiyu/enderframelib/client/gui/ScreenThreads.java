package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.SessionInput;

import java.util.function.BiConsumer;

/**
 * 画面の受け皿（値の変化・動作・ドロップ）を Minecraft のスレッドで呼ぶ形に包む（論理の側から呼ばれる。計画書 §1.18 決定 CE）。
 */
final class ScreenThreads {
    private ScreenThreads() {}

    /** 受け皿を Minecraft のスレッドで呼ぶ形に包む（null は null のまま）。 */
    static BiConsumer<String, String> toGame(BiConsumer<String, String> cb) {
        return cb == null ? null : (a, b) -> ClientLogicThreads.toGame(() -> cb.accept(a, b));
    }

    static SessionInput.ActionCallback toGame(SessionInput.ActionCallback cb) {
        return cb == null ? null : (action, element, button) -> ClientLogicThreads.toGame(() -> cb.onAction(action, element, button));
    }

    static WebDragDropController.DropCallback toGame(WebDragDropController.DropCallback cb) {
        return cb == null ? null : (dragged, target, action) -> ClientLogicThreads.toGame(() -> cb.onDrop(dragged, target, action));
    }
}
