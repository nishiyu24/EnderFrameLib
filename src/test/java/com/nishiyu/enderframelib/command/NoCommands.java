package com.nishiyu.enderframelib.command;

import java.util.Set;

/** ほかの MOD のコマンドを使わない試験が、公開 API を作るときに渡す空の置き場。 */
public final class NoCommands {
    private NoCommands() {}

    public static AddedCommands none() { return new AddedCommands(Set::of); }
}
