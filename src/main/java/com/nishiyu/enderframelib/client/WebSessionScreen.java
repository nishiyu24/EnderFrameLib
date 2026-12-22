package com.nishiyu.enderframelib.client;

/**
 * Web のセッションを表示している画面（M4-6a。描画の側〈メディアの管理〉が、開いている画面のセッションを画面の型を知らずに引くための口。
 * 画面の {@code EnderScreenHost} が継ぐ）。
 */
public interface WebSessionScreen {
    /** 表示しているセッションの ID（無ければ空か null）。 */
    String getWebSessionId();
}
