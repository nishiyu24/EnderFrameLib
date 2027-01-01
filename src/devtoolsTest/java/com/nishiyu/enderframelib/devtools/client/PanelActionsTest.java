package com.nishiyu.enderframelib.devtools.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.devtools.pagetest.PageTests;
import com.nishiyu.enderframelib.resource.SourcedText;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** パネルの「ツール」のボタンの中身（EF13-12）。替えるのは、ゲームに頼む所だけ。 */
class PanelActionsTest {
    private static final String PAGE = "devtools_actions";

    @TempDir Path folder;
    /** 答えの行（言葉の鍵か、字そのもの）と、ゲームに頼んだこと。 */
    private final List<String> said = new CopyOnWriteArrayList<>(), asked = new ArrayList<>();
    private @Nullable BlockHitResult looksAt;
    private @Nullable CommandNode<?> commands;
    private boolean inWorld = true;
    private PageTestCommand tests;
    private AiCommand ai;
    private PanelActions actions;

    private final PanelActions.Game game = new PanelActions.Game() {
        @Override
        public boolean send(String command) {
            if (inWorld) asked.add("/" + command);
            return inWorld;
        }

        @Override public @Nullable BlockHitResult looksAt() { return looksAt; }

        @Override public Direction facing() { return Direction.SOUTH; }

        @Override public @Nullable CommandNode<?> commands() { return commands; }

        @Override public void copyAiSettings() { asked.add("copy"); }

        @Override public void openDesktop() { asked.add("desktop"); }

        @Override public void openThemes() { asked.add("themes"); }
    };

    @BeforeEach
    void start() throws IOException {
        ClientTemplateManager.clearCache();
        ClientTemplateManager.addSource(name -> name.equals("mymod:shop") ? SourcedText.own("<p id=gold>{{gold}}</p>", name) : null);
        PageTests pages = new PageTests(folder.resolve("tests"), folder.resolve("results"));
        Files.createDirectories(pages.tests());
        tests = new PageTestCommand(pages);
        ai = new AiCommand(folder.resolve("game"));
        Files.createDirectories(folder.resolve("game"));
        actions = new PanelActions(new FrameProfile(), tests, ai, new ProblemWatch(line -> { }, Runnable::run), new ClientTools.DevKit(folder.resolve("kit")), game);
    }

    @AfterEach
    void stop() {
        ai.link().close();
        run("profile.stop");
        ClientWebManager.clearSession(PAGE);
        ClientTemplateManager.clearSources();
        ClientTemplateManager.clearCache();
    }

    /** ボタンを押し、その場で出た答えを返す。 */
    private List<String> run(String name) {
        said.clear();
        actions.run(name, line -> said.add(line.getContents() instanceof TranslatableContents words ? words.getKey() : line.getString()));
        return List.copyOf(said);
    }

    /** 裏で動かす試験が終わるまで待つ。 */
    private String finished(String name) throws InterruptedException {
        run(name);
        for (long end = System.nanoTime() + 60_000_000_000L; said.stream().noneMatch(line -> line.endsWith("test.done")) && System.nanoTime() < end; ) Thread.sleep(5);
        assertTrue(said.stream().anyMatch(line -> line.endsWith("test.done")), said.toString());
        while (tests.running()) Thread.sleep(1);
        return said.toString();
    }

    private static String html() throws IOException {
        try (InputStream in = PanelActionsTest.class.getResourceAsStream("/assets/enderframelib_devtools/enderframe_ui/panel.html")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("panel.html のツールのボタンは、全て何かをする。ボタンの見た目を決める値も、全て panel.html が使っている")
    void everyButtonDoesSomething() throws Exception {
        String html = html();
        TreeSet<String> buttons = new TreeSet<>();
        for (Matcher m = Pattern.compile("onclick=\"tool:([^\"{]+)").matcher(html); m.find(); ) buttons.add(m.group(1));
        assertTrue(buttons.size() > 20 && buttons.remove("test/"), buttons.toString());
        List<String> nothing = new ArrayList<>();
        for (String name : buttons) {
            Map<String, Object> before = actions.state();
            asked.clear();
            if (run(name).isEmpty() && asked.isEmpty() && before.equals(actions.state())) nothing.add(name);
        }
        assertEquals(List.of(), nothing);
        assertEquals(List.of(), actions.state().keySet().stream().filter(key -> !html.contains(key)).toList());
    }

    @Test
    @DisplayName("計測: 始めると、ボタンが見る・やめるに替わる。表には、開いているページの段が出る。やめると元に戻る")
    void measures() {
        SessionContext page = ClientWebManager.getOrCreateSession(PAGE);
        page.post(() -> page.loadLocalHtml("<p>a</p>", 100, 100));
        SessionTesting.step(page);
        assertEquals(List.of(false, true), List.of(actions.state().get("measuring"), actions.state().get("not_measuring")));
        assertEquals(List.of("commands.enderframelib_devtools.profile.started"), run("profile.start"));
        assertEquals(List.of(true, false), List.of(actions.state().get("measuring"), actions.state().get("not_measuring")));
        page.post(() -> page.dom().querySelector("p").setTextContent("b"));
        SessionTesting.step(page);
        assertTrue(run("profile.report").stream().anyMatch(line -> line.startsWith("engine ")), said.toString());
        run("profile.reset");
        assertFalse(run("profile.stop").stream().anyMatch(line -> line.startsWith("engine ")), "消した分は出ない: " + said);
        assertEquals(false, actions.state().get("measuring"));
    }

    @Test
    @DisplayName("ページの試験: 全てと 1 つだけを動かせる。撮った絵を認めると、次は合格する")
    void runsPageTests() throws Exception {
        assertEquals(List.of(false, List.of()), List.of(actions.state().get("has_tests"), actions.state().get("tests")));
        for (String name : List.of("one", "two")) {
            Files.writeString(folder.resolve("tests/" + name + ".json"), "{\"page\": \"mymod:shop\", \"size\": [60, 40], \"values\": {\"gold\": 120}, \"steps\": [{\"expect\": \"#gold\", \"text\": \"120\"}, {\"shot\": \"" + name + "\"}]}");
        }
        assertEquals(List.of(true, List.of(Map.of("name", "one"), Map.of("name", "two"))), List.of(actions.state().get("has_tests"), actions.state().get("tests")));
        String first = finished("tests");
        assertTrue(first.contains("one: no accepted picture yet") && first.contains("two: no accepted picture yet"), first);
        String alone = finished("test/two");
        assertTrue(alone.contains("two: no accepted picture yet") && !alone.contains("one:"), alone);
        assertEquals(List.of("commands.enderframelib_devtools.test.accepted"), run("tests.accept"));
        assertEquals("[commands.enderframelib_devtools.test.done]", finished("tests"));
    }

    @Test
    @DisplayName("AI のツール: ページだけ・ゲームも・切る、を選べる。設定をコピーできる")
    void connectsAiTools() {
        List<String> keys = List.of("ai_off", "ai_pages", "ai_game");
        for (String way : List.of("ai_pages", "ai_game", "ai_off")) {
            assertFalse(run(way.replace('_', '.')).isEmpty());
            assertEquals(List.of(way), keys.stream().filter(key -> actions.state().get(key).equals(true)).toList());
        }
        assertEquals(List.of("enderframelib_devtools.panel.ai.copied"), run("ai.copy"));
        assertEquals(List.of("copy"), asked);
    }

    @Test
    @DisplayName("画面を置く: 見ている面の手前に、こちらを向けて、決めた大きさで置く。見ていなければ、置かずに言う")
    void placesAScreen() {
        assertEquals(List.of("enderframelib_devtools.panel.place.look"), run("place"));
        assertEquals(List.of(), asked);
        looksAt = new BlockHitResult(Vec3.ZERO, Direction.UP, new BlockPos(1, -61, 3), false);
        run("place");
        assertEquals(List.of("/ef dev place 1 -60 3 north 3 2"), asked, "床なら、プレイヤーの方を向く");
        looksAt = new BlockHitResult(Vec3.ZERO, Direction.EAST, new BlockPos(1, -60, 3), false);
        for (String step : List.of("wider", "wider", "taller", "narrower", "shorter", "shorter")) run("place." + step);
        assertEquals(List.of("enderframelib_devtools.panel.sent"), run("place"));
        assertEquals("/ef dev place 2 -60 3 east 4 1", asked.getLast(), "壁なら、その面の向き");
        for (int i = 0; i < 20; i++) for (String step : List.of("wider", "shorter")) run("place." + step);
        assertEquals(List.of(16, 1), List.of(actions.state().get("place_wide"), actions.state().get("place_high")), "コマンドが受け取る大きさまで");
    }

    @Test
    @DisplayName("ワールドの物のボタンは、この人が使えるコマンドがあるときだけ出し、同じコマンドを送る")
    void asksTheServer() {
        List<String> keys = List.of("no_world", "can_give", "can_item", "can_place");
        assertEquals(List.of(true, false, false, false), keys.stream().map(actions.state()::get).toList());
        CommandDispatcher<Object> server = new CommandDispatcher<>();
        server.register(LiteralArgumentBuilder.literal("ef").then(LiteralArgumentBuilder.literal("dev").then(LiteralArgumentBuilder.literal("item")).then(LiteralArgumentBuilder.literal("place"))));
        commands = server.getRoot();
        assertEquals(List.of(false, false, true, true), keys.stream().map(actions.state()::get).toList());
        server.register(LiteralArgumentBuilder.literal("give"));
        assertEquals(List.of(false, true, true, true), keys.stream().map(actions.state()::get).toList());
        for (String name : List.of("rod", "item", "problems.server")) assertEquals(List.of("enderframelib_devtools.panel.sent"), run(name));
        assertEquals(List.of("/give @s enderframelib_devtools:display_rod", "/ef dev item", "/ef dev problems server"), asked);
        inWorld = false;
        assertEquals(List.of(), run("item"), "送っていなければ、送ったとは言わない");
    }

    @Test
    @DisplayName("ブラウザで試すためのファイルを書き出し、書いた所を言う。サンプルのデスクトップと、テーマを見比べるページを開ける")
    void exportsTheKit() throws IOException {
        assertEquals(List.of("commands.enderframelib_devtools.devkit.exported"), run("devkit"));
        try (var files = Files.walk(folder.resolve("kit"))) {
            assertTrue(files.filter(Files::isRegularFile).count() > 2);
        }
        run("desktop");
        run("themes");
        assertEquals(List.of("desktop", "themes"), asked);
    }
}
