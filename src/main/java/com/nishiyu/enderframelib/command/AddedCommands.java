package com.nishiyu.enderframelib.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.nishiyu.enderframelib.EnderFrameLib;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/**
 * ほかの MOD が {@code /ef} に足したコマンド（EF13-10）。1 つの MOD が持つのは {@code /ef} の次の 1 語だけで、語が重なれば、足すときに断る（どちらの
 * MOD のものか分からないまま、混ざって動かないように）。MOD の起動は並んで進むので、どのスレッドから足してもよい。
 */
public final class AddedCommands {
    /** 本体のコマンドの、2 つの名前。どちらにも、同じ木がある。 */
    public static final List<String> ROOTS = List.of("enderframe", "ef");
    private static final Pattern WORD = Pattern.compile("[a-z0-9_-]+");

    private record Added(String modId, String word, BiConsumer<LiteralArgumentBuilder<CommandSourceStack>, CommandBuildContext> build) {}

    private final Supplier<Set<String>> own;
    /** 語 → 足した側ごとの中身。1 つの語の中身は、全て同じ MOD のもの。 */
    private final Map<String, Map<CommandSide, Added>> words = new LinkedHashMap<>();

    /** @param own 本体の語（サーバーとクライアントの両方の分） */
    public AddedCommands(Supplier<Set<String>> own) { this.own = own; }

    /** @throws IllegalArgumentException 語が使えない字を含むか、本体かほかの MOD のものか、この MOD がもう別の語を持っている */
    public synchronized void add(CommandSide side, String modId, String word, BiConsumer<LiteralArgumentBuilder<CommandSourceStack>, CommandBuildContext> build) {
        if (modId.isBlank() || !WORD.matcher(word).matches()) throw new IllegalArgumentException("'" + modId + "' cannot add /ef " + word + ": use a mod id, and a word of a-z, 0-9, _ and -");
        if (own.get().contains(word)) throw new IllegalArgumentException(modId + " cannot add /ef " + word + ": it is a command of " + EnderFrameLib.MODID);
        words.forEach((other, sides) -> {
            String owner = sides.values().iterator().next().modId;
            if (other.equals(word) && !owner.equals(modId)) throw new IllegalArgumentException(modId + " cannot add /ef " + word + ": " + owner + " has it already");
            if (!other.equals(word) && owner.equals(modId)) throw new IllegalArgumentException(modId + " cannot add /ef " + word + ": it has /ef " + other + ", put the command below that");
            if (other.equals(word) && sides.containsKey(side)) throw new IllegalArgumentException(modId + " adds /ef " + word + " twice");
        });
        words.computeIfAbsent(word, w -> new EnumMap<>(CommandSide.class)).put(side, new Added(modId, word, build));
    }

    private synchronized List<Added> of(CommandSide side) {
        return words.values().stream().filter(sides -> sides.containsKey(side)).map(sides -> sides.get(side)).toList();
    }

    /**
     * {@code side} に足された全ての語を登録する。本体のコマンドを登録した後に呼ぶ: Brigadier は同じ名前の木を 1 つにまとめ、使える人の条件は先に
     * 登録した方（本体）のものを残す。サーバーを始めるときと {@code /reload} のたびに呼ばれる。1 つの MOD が木を作れなくても、ほかのコマンドは使える。
     */
    public void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandSide side, CommandBuildContext context) {
        for (Added each : of(side)) {
            try {
                List<LiteralArgumentBuilder<CommandSourceStack>> trees = new ArrayList<>(); // 全て作れてから登録する（片方の名前にだけ出ないように）
                for (String root : ROOTS) {
                    LiteralArgumentBuilder<CommandSourceStack> at = Commands.literal(each.word);
                    each.build.accept(at, context);
                    trees.add(Commands.literal(root).then(at));
                }
                trees.forEach(dispatcher::register);
            } catch (RuntimeException e) {
                EnderFrameLib.LOGGER.error("[EnderFrameLib] {} could not build its command /ef {}", each.modId, each.word, e);
            }
        }
    }
}
