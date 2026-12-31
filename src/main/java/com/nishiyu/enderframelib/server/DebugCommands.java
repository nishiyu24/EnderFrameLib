package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.nishiyu.enderframelib.network.Traffic;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * {@code /ef debug server}: サーバーが持つページと状態・見ている人の数・送った量（EF0-2）。値の中身は出さない。続きの無い {@code /ef debug} は、
 * 専用サーバーの入力からはここへ、遊んでいる人からはクライアントの側（{@code ClientDebug}）へ行く。
 */
final class DebugCommands {
    private static final int CHAT_ROWS = 12;

    private DebugCommands() {}

    static ArgumentBuilder<CommandSourceStack, ?> buildDebug() {
        return Commands.literal("debug").executes(c -> show(c.getSource())).then(Commands.literal("server").executes(c -> show(c.getSource())));
    }

    private static int show(CommandSourceStack source) {
        String all = report(Traffic.totals(), source.getServer().getAverageTickTimeNanos() / 1e6);
        List<String> lines = all.lines().toList();
        boolean chat = source.isPlayer();
        lines.stream().limit(chat ? CHAT_ROWS + 1 : Long.MAX_VALUE).forEach(l -> source.sendSuccess(() -> Component.literal(l), false));
        int more = lines.size() - 1 - CHAT_ROWS;
        MutableComponent label = more > 0 ? Component.translatable("enderframelib.debug.copy_all", more) : Component.translatable("enderframelib.debug.copy");
        if (chat) source.sendSuccess(() -> label.withStyle(s -> s.withColor(ChatFormatting.GREEN)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, all))), false);
        return 1;
    }

    /** 初めの 1 行がまとめ、次に送った量（種類ごと）、残りは状態ごと。 */
    static String report(Map<String, Traffic.Sent> traffic, double tickMs) {
        List<String> out = new ArrayList<>();
        out.add(String.format(Locale.ROOT, "EnderFrameLib server: tick %.1f ms, %d state(s), %d with a page, %d viewer(s), %d action(s) dropped", tickMs, UIStateManager.stateCount(),
                UIStateManager.pageIds().size(), UIStateManager.viewerCount(), PlayerRateLimiter.droppedCount()));
        traffic.forEach((type, sent) -> out.add(String.format(Locale.ROOT, "sent %s  %d packet(s)  %.1f KB", type, sent.packets(), sent.bytes() / 1024.0)));
        for (String id : new TreeSet<>(UIStateManager.stateIds())) {
            UIStateImpl state = UIStateManager.find(id);
            if (state != null) out.add(id + "  " + (state.hasPage() ? "page " + state.describeSize() : "template " + state.templateId()) + "  viewers " + state.viewers().size());
        }
        return String.join("\n", out);
    }
}
