package com.nishiyu.enderframelib.server;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;

/**
 * コマンドの返事（EF5-6）。文は言語ファイルの {@code commands.enderframelib.*} にあり、読む人のゲームがその人の言語で出す（サーバーのコンソールは
 * 英語）。
 */
final class Replies {
    private Replies() {}

    /** 鍵 {@code commands.enderframelib.<key>} の文。パケットで送れない型の値は、文字にして渡す。 */
    static Component text(String key, Object... args) {
        Object[] sent = Arrays.stream(args)
                .map(a -> a instanceof Component || a instanceof Number || a instanceof Boolean ? a : String.valueOf(a)).toArray();
        return Component.translatable("commands.enderframelib." + key, sent);
    }

    /** 打った人だけに知らせる。 */
    static void tell(CommandSourceStack source, String key, Object... args) {
        source.sendSuccess(() -> text(key, args), false);
    }

    /** 打った人と、ほかの管理者に知らせる。 */
    static void done(CommandSourceStack source, String key, Object... args) {
        source.sendSuccess(() -> text(key, args), true);
    }

    /** できなかったことを知らせる。コマンドの結果（0）を返す。 */
    static int fail(CommandSourceStack source, String key, Object... args) {
        source.sendFailure(text(key, args));
        return 0;
    }

    static int noUi(CommandSourceStack source, ResourceLocation ui) {
        return fail(source, "ui.none", ui, ui.getNamespace(), ui.getPath());
    }
}
