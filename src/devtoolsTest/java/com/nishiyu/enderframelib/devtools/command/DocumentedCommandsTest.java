package com.nishiyu.enderframelib.devtools.command;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import com.nishiyu.enderframelib.command.AddedCommands;
import com.nishiyu.enderframelib.command.CommandSide;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.server.CommandLines;
import com.nishiyu.enderframelib.server.EnderFrameCommands;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 文書に書いたコマンドが、本体と DevTools を入れたゲームで、そのまま打てる（EF6-2・EF13-11）。 */
class DocumentedCommandsTest {
    private static final Pattern PRE = Pattern.compile("<pre><code[^>]*>(.*?)</code></pre>", Pattern.DOTALL);
    /** 人の手の試験の手順書は、文の中の {@code /} で始まる命令もそのまま打つ。ほかの文書の文の中には、{@code /ef state set} のような名前だけもある。 */
    private static final Pattern PRE_OR_INLINE = Pattern.compile("<code[^>]*>(.*?)</code>", Pattern.DOTALL);
    private static final Pattern PLACEHOLDER = Pattern.compile("<([a-z_]+)(?:…|\\.\\.\\.)?>");
    /** クライアントが登録するコマンド。 */
    private static final Set<String> CLIENT_ONLY = Set.of("ef debug", "ef settings", "ef dev desktop", "ef dev themes", "ef dev devkit", "ef dev problems", "ef dev test", "ef dev test shop", "ef dev ai", "ef dev ai on", "ef dev ai off", "ef dev test accept", "ef dev profile start", "ef dev profile report", "ef dev profile stop", "ef dev profile reset");
    /** 書式の {@code <名前>} に入れる値。ID とチャンネルの名前には、文書が勧める {@code MOD:名前} を使う。 */
    private static final Map<String, String> SAMPLES = Map.ofEntries(
            Map.entry("targets", "@a"), Map.entry("players", "@a"), Map.entry("ui_id", "mymod:menu/shop"), Map.entry("template_id", "mymod:panel"),
            Map.entry("session_id", "mymod:board"), Map.entry("instance_id", "block:minecraft:overworld/1,64,-3"), Map.entry("id", "mymod:sign"),
            Map.entry("channel", "mymod:stats"), Map.entry("snbt", "{kills:12}"), Map.entry("key", "hp"), Map.entry("value", "45%"), Map.entry("html", "<b>x</b>"),
            Map.entry("width", "640"), Map.entry("height", "360"), Map.entry("px_w", "640"), Map.entry("px_h", "360"), Map.entry("pos", "~ ~1 ~"),
            Map.entry("facing", "north"), Map.entry("blocks_w", "3"), Map.entry("blocks_h", "2"), Map.entry("width_blocks", "2.4"), Map.entry("height_blocks", "1.5"),
            Map.entry("orientation", "billboard"), Map.entry("seconds", "8"), Map.entry("interactive", "true"), Map.entry("destroy_blocks", "true"));

    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
    private final CommandSourceStack admin = new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, 2, "admin", Component.literal("admin"), null, null);

    @BeforeEach
    void register() {
        EnderFrameCommands.register(dispatcher);
        AddedCommands added = new AddedCommands(EnderFrameCommands::ownWords);
        added.add(CommandSide.SERVER, DevTools.MODID, "dev", (dev, context) -> DevCommands.build(dev));
        added.register(dispatcher, CommandSide.SERVER, null);
    }

    private static List<String> documented() throws IOException {
        List<String> lines = new ArrayList<>();
        List<Path> docs;
        try (Stream<Path> files = Files.list(Path.of("docs"))) {
            docs = files.filter(f -> f.toString().endsWith(".html")).sorted().toList();
        }
        for (Path doc : docs) {
            boolean steps = doc.getFileName().toString().startsWith("TEST_SPEC_");
            Matcher block = (steps ? PRE_OR_INLINE : PRE).matcher(Files.readString(doc));
            while (block.find()) {
                for (String raw : block.group(1).split("\\R")) {
                    if (steps && !raw.startsWith("/")) continue;
                    String line = raw.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#x27;", "'").replace("&amp;", "&")
                            .replaceFirst("\\s{2,}#\\s.*$", "").strip().replaceFirst("^/", "");
                    if ((line.startsWith("ef ") || line.startsWith("enderframe ")) && !CLIENT_ONLY.contains(line.replaceFirst("^enderframe ", "ef "))) lines.add(line);
                }
            }
        }
        return lines;
    }

    /** {@code [...]} を省いた形と書いた形の全て。 */
    private static List<String> forms(String line) {
        int open = line.indexOf('[');
        if (open < 0) return List.of(line.strip().replaceAll("\\s+", " "));
        int close = open, depth = 0;
        do depth += line.charAt(close) == '[' ? 1 : line.charAt(close) == ']' ? -1 : 0; while (depth > 0 && ++close < line.length());
        String before = line.substring(0, open), after = line.substring(close + 1);
        List<String> out = new ArrayList<>(forms(before + after));
        out.addAll(forms(before + line.substring(open + 1, close) + after));
        return out;
    }

    private static boolean isSyntax(String line) { return PLACEHOLDER.matcher(line).find() && !line.contains("</"); }

    @Test
    @DisplayName("文書の例が、そのまま打てる")
    void examplesRun() throws IOException {
        List<String> examples = documented().stream().filter(l -> !isSyntax(l)).toList();
        assertTrue(examples.size() >= 25, "例が少なすぎる: " + examples);
        CommandLines.allRun(dispatcher, admin, examples);
    }

    @Test
    @DisplayName("文書の書式は、省いた形も含めて全て打てる。ID とチャンネルに MOD:名前 を使える")
    void documentedSyntaxRuns() throws IOException {
        List<String> lines = new ArrayList<>();
        for (String syntax : documented().stream().filter(DocumentedCommandsTest::isSyntax).toList()) {
            for (String form : forms(syntax)) lines.add(PLACEHOLDER.matcher(form).replaceAll(m -> {
                String sample = SAMPLES.get(m.group(1));
                assertTrue(sample != null, "サンプルの値が無い: <" + m.group(1) + "> " + syntax);
                return Matcher.quoteReplacement(sample);
            }));
        }
        assertTrue(lines.size() >= 60, "書式が少なすぎる: " + lines.size());
        CommandLines.allRun(dispatcher, admin, lines);
    }
}
