package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.common.LogicLoop;

import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * MOD のセッションの論理のスレッドを動かす実行器（M3f-9b。計画書 §1.18 決定 CE）。セッションごとに直列の仕事の列（{@link LogicLoop}）を
 * 持ち、その仕事をここで渡す実行器で動かす（セッションが何枚あっても、スレッドの数は実行器が決める）。既定は呼び手のスレッド（テスト・
 * ゲームの外。経路は同じで、仕事がどのスレッドで動くかだけが違う）。セッションを作るときに読む。
 */
public final class ClientLogicThreads {
    private static volatile Executor executor = LogicLoop.CALLER;
    /**
     * 論理の側から Minecraft に触る仕事（パケット・音・画面・クリップボード・利用者の受け皿）を動かす実行器。既定は呼び手のスレッド
     * （論理のスレッドが呼び手のスレッドで回る間は、そのまま Minecraft のスレッド）。ワーカーで回すホストは Minecraft のスレッドへ渡す実行器を渡す。
     */
    private static volatile Executor game = LogicLoop.CALLER;

    private ClientLogicThreads() {}

    /** これから作るセッションの論理のスレッドを動かす実行器。 */
    public static Executor executor() {
        return executor;
    }

    /** これから作るセッションの論理のスレッドを動かす実行器を替える（ホストの起動のとき）。 */
    public static void use(Executor e) {
        executor = Objects.requireNonNull(e, "executor");
    }

    /** 論理の側から Minecraft に触る仕事を Minecraft のスレッドで動かす（決定 CE ④。論理のスレッドは Minecraft の状態を触らない）。 */
    public static void toGame(Runnable task) {
        game.execute(task);
    }

    /** 論理の側から Minecraft に触る仕事を動かす実行器を替える（ホストの起動のとき）。 */
    public static void useGame(Executor e) {
        game = Objects.requireNonNull(e, "game");
    }
}
