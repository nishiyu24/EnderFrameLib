package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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

/** 文書に書いたコマンドと、Tab の候補から選んだコマンドが、そのまま打てる（EF6-2）。 */
class CommandLinesTest {
    private static final Pattern PRE = Pattern.compile("<pre><code[^>]*>(.*?)</code></pre>", Pattern.DOTALL);
    /** 人の手の試験の手順書は、文の中の {@code /} で始まる命令もそのまま打つ。ほかの文書の文の中には、{@code /ef state set} のような名前だけもある。 */
    private static final Pattern PRE_OR_INLINE = Pattern.compile("<code[^>]*>(.*?)</code>", Pattern.DOTALL);
    private static final Pattern PLACEHOLDER = Pattern.compile("<([a-z_]+)(?:…|\\.\\.\\.)?>");
    /** クライアントが登録するコマンド。 */
    private static final Set<String> CLIENT_ONLY = Set.of("ef debug", "ef settings");
    /** 書式の {@code <名前>} に入れる値。ID とチャンネルの名前には、文書が勧める {@code MOD:名前} を使う。 */
    private static final Map<String, String> SAMPLES = Map.ofEntries(
            Map.entry("targets", "@a"), Map.entry("players", "@a"), Map.entry("ui_id", "mymod:menu/shop"), Map.entry("template_id", "mymod:panel"),
            Map.entry("session_id", "mymod:board"), Map.entry("instance_id", "block:minecraft:overworld/1,64,-3"), Map.entry("id", "mymod:sign"),
            Map.entry("channel", "mymod:stats"), Map.entry("snbt", "{kills:12}"), Map.entry("key", "hp"), Map.entry("value", "45%"), Map.entry("html", "<b>x</b>"),
            Map.entry("width", "640"), Map.entry("height", "360"), Map.entry("px_w", "640"), Map.entry("px_h", "360"), Map.entry("pos", "~ ~1 ~"),
            Map.entry("facing", "north"), Map.entry("blocks_w", "3"), Map.entry("blocks_h", "2"), Map.entry("width_blocks", "2.4"), Map.entry("height_blocks", "1.5"),
            Map.entry("orientation", "billboard"), Map.entry("interactive", "true"), Map.entry("destroy_blocks", "true"));

    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
    /** 失敗の返事の鍵。 */
    private final List<String> said = new ArrayList<>();
    private final CommandSourceStack admin = new CommandSourceStack(new CommandSource() {
        @Override public void sendSystemMessage(Component message) { // Minecraft が赤い空の文に包む
            said.add(((TranslatableContents) message.getSiblings().getFirst().getContents()).getKey());
        }
        @Override public boolean acceptsSuccess() { return false; }
        @Override public boolean acceptsFailure() { return true; }
        @Override public boolean shouldInformAdmins() { return false; }
    }, Vec3.ZERO, Vec2.ZERO, null, 2, "admin", Component.literal("admin"), null, null);

    @BeforeEach
    void register() {
        EnderFrameServerState.clearAll();
        EnderFrameDataPackManager.load(Map.of(ResourceLocation.parse("mymod:menu"), com.nishiyu.enderframelib.resource.SourcedText.own("<p>menu</p>")));
        EnderFrameCommands.register(dispatcher);
    }

    @AfterEach
    void clear() { EnderFrameServerState.clearAll(); }

    /** 打てなければ、その理由。 */
    private String problem(String line) {
        // @s などを読むには、単体試験に無いエンティティの登録簿が要る。相手の書き方は Minecraft のものなので、人の名前に替えて読む
        ParseResults<CommandSourceStack> parsed = dispatcher.parse(line.replaceAll("@[aeprs](\\[[^\\]]*])?", "Steve"), admin);
        if (!parsed.getExceptions().isEmpty()) return parsed.getExceptions().values().iterator().next().getMessage();
        if (parsed.getReader().canRead()) return "読み残し: " + parsed.getReader().getRemaining();
        CommandContextBuilder<CommandSourceStack> last = parsed.getContext();
        while (last.getChild() != null) last = last.getChild();
        return last.getCommand() == null ? "途中で終わっている" : null;
    }

    private void allRun(List<String> lines) {
        List<String> bad = new ArrayList<>();
        for (String line : lines) {
            String problem = problem(line);
            if (problem != null) bad.add(line + "  ← " + problem);
        }
        assertTrue(bad.isEmpty(), bad.size() + "/" + lines.size() + " 行が打てない:\n  " + String.join("\n  ", bad));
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
                    if ((line.startsWith("ef ") || line.startsWith("enderframe ")) && !CLIENT_ONLY.contains(line)) lines.add(line);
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
        allRun(examples);
    }

    @Test
    @DisplayName("文書の書式は、省いた形も含めて全て打てる。ID とチャンネルに MOD:名前 を使える")
    void documentedSyntaxRuns() throws IOException {
        List<String> lines = new ArrayList<>();
        for (String syntax : documented().stream().filter(CommandLinesTest::isSyntax).toList()) {
            for (String form : forms(syntax)) lines.add(PLACEHOLDER.matcher(form).replaceAll(m -> {
                String sample = SAMPLES.get(m.group(1));
                assertTrue(sample != null, "見本の値が無い: <" + m.group(1) + "> " + syntax);
                return Matcher.quoteReplacement(sample);
            }));
        }
        assertTrue(lines.size() >= 60, "書式が少なすぎる: " + lines.size());
        allRun(lines);
    }

    @Test
    @DisplayName("使えない字と長すぎる ID は、その ID の所で、理由を言って断る")
    void wrongIdsAreRefusedWhereTheyStand() {
        for (String id : List.of("a+b", "看板", "\"mymod:board\"", "x".repeat(129))) {
            CommandSyntaxException e = assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("ef session info " + id, admin), id);
            assertEquals("ef session info ".length(), e.getCursor(), id);
            assertEquals("commands.enderframelib.ui.invalid_id", ((TranslatableContents) ((Component) e.getRawMessage()).getContents()).getKey());
        }
        assertEquals(null, problem("ef session info " + "x".repeat(128)));
    }

    @Test
    @DisplayName("できない命令は、理由を言って 0 を返し、頁を作らず、ほかの状態を替えない")
    void impossibleCommandsChangeNothing() throws CommandSyntaxException {
        UIStateManager.getOrCreateState("mymod:panel", "holo_mymod:sign");
        String page = "mymod:menu";
        for (String[] c : new String[][] {{"ef session load mymod:board mymod:nothing", "ui.none"}, {"ef session load holo_mymod:sign " + page, "ui.conflict"},
                {"ef session clear mymod:nobody", "session.none"}, {"ef hologram spawn mymod:sign 0 0 0 " + page, "ui.conflict"},
                {"ef hologram spawn mymod:sign2 0 0 0 " + page + " 2 1 sideways", "hologram.orientation"},
                {"ef hologram remove mymod:sign", "hologram.none"}, {"ef publish mymod,stats {a:1}", "publish.invalid_channel"}}) {
            said.clear();
            assertEquals(0, dispatcher.execute(c[0], admin), c[0]);
            assertEquals(List.of("commands.enderframelib." + c[1]), said, c[0]);
        }
        assertEquals(Set.of(), UIStateManager.pageIds());
        assertEquals("mymod:panel", UIStateManager.findState("holo_mymod:sign").templateId());
        assertEquals(Set.of(), ServerPubSubManager.channelNames());
    }

    @Test
    @DisplayName("Tab の候補を選ぶと、そのまま打てる")
    void suggestionsRun() {
        UIStateManager.getOrCreatePage("mymod:board/1");
        UIStateManager.getOrCreateState("mymod:panel", "block:minecraft:overworld/1,64,-3");
        HologramRegistry.register(new ServerHologram("mymod:sign", ResourceLocation.parse("overworld"), "mymod:board/1", 0, 0, 0, 1, 1, 0, true, true));
        ServerPubSubManager.publish("mymod:stats", Map.of("kills", 1));
        List<String> lines = new ArrayList<>();
        for (String[] ask : new String[][] {{"ef session info ", ""}, {"ef session clear ", ""}, {"ef session load ", " mymod:menu"}, {"ef state info ", ""},
                {"ef state clear ", ""}, {"ef state set ", " hp 1"}, {"ef hologram remove ", ""}, {"ef hologram bind mymod:sign ~ ~ ~ ", ""},
                {"ef item session ", " @a"}, {"ef publish ", " {a:1}"}}) {
            List<Suggestion> offered = dispatcher.getCompletionSuggestions(dispatcher.parse(ask[0], admin)).join().getList();
            if (offered.isEmpty()) lines.add(ask[0] + "（候補が無い）");
            for (Suggestion s : offered) lines.add(s.apply(ask[0]) + ask[1]);
        }
        allRun(lines);
    }
}
