package com.nishiyu.enderframelib.devtools.client;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

/** ツールの答えの行き先: コマンドならチャット、パネルのボタンならパネル。ツールの中身は、どちらから呼ばれたかを知らない（EF13-12）。Minecraft のスレッド。 */
interface Answer {
    void say(Component line);

    /** できなかった理由。 */
    default void failed(Component why) { say(why.copy().withStyle(ChatFormatting.RED)); }

    static Answer to(CommandSourceStack source) {
        return new Answer() {
            @Override public void say(Component line) { source.sendSuccess(() -> line, false); }

            @Override public void failed(Component why) { source.sendFailure(why); }
        };
    }
}
