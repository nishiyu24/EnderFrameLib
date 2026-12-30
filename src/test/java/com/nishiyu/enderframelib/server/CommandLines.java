package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertTrue;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.CommandContextBuilder;
import net.minecraft.commands.CommandSourceStack;
import java.util.ArrayList;
import java.util.List;

/** コマンドの行が、打てる形か。 */
public final class CommandLines {
    private CommandLines() {}

    /** 打てなければ、その理由。 */
    public static String problem(CommandDispatcher<CommandSourceStack> dispatcher, CommandSourceStack source, String line) {
        // @s などを読むには、単体試験に無いエンティティの登録簿が要る。相手の書き方は Minecraft のものなので、人の名前に替えて読む
        ParseResults<CommandSourceStack> parsed = dispatcher.parse(line.replaceAll("@[aeprs](\\[[^\\]]*])?", "Steve"), source);
        if (!parsed.getExceptions().isEmpty()) return parsed.getExceptions().values().iterator().next().getMessage();
        if (parsed.getReader().canRead()) return "読み残し: " + parsed.getReader().getRemaining();
        CommandContextBuilder<CommandSourceStack> last = parsed.getContext();
        while (last.getChild() != null) last = last.getChild();
        return last.getCommand() == null ? "途中で終わっている" : null;
    }

    /** 全て打てる。 */
    public static void allRun(CommandDispatcher<CommandSourceStack> dispatcher, CommandSourceStack source, List<String> lines) {
        List<String> bad = new ArrayList<>();
        for (String line : lines) {
            String problem = problem(dispatcher, source, line);
            if (problem != null) bad.add(line + "  ← " + problem);
        }
        assertTrue(bad.isEmpty(), bad.size() + "/" + lines.size() + " 行が打てない:\n  " + String.join("\n  ", bad));
    }
}
