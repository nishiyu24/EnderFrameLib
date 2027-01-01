package com.nishiyu.enderframelib.devtools.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** MCP の規格の、ツールの一覧と呼び出し（EF13-8）。 */
class McpServerTest {
    private static final String META = "\"_meta\": {\"io.modelcontextprotocol/protocolVersion\": \"2026-07-28\", \"io.modelcontextprotocol/clientCapabilities\": {}}";

    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private final List<String> out = Collections.synchronizedList(new ArrayList<>());

    /** {@code lines} を送り、相手が閉じた後の、全ての答え。 */
    private List<JsonObject> say(McpServer.Tools tools, String... lines) throws Exception {
        out.clear();
        new McpServer(tools, "9.9", "Use them.", List.of(Map.of("name", "pages", "inputSchema", Map.of("type", "object"))), out::add).serve(new BufferedReader(new StringReader(String.join("\n", lines))));
        for (String line : out) assertFalse(line.contains("\n"), "1 行に 1 つ");
        return out.stream().map(line -> JsonParser.parseString(line).getAsJsonObject()).toList();
    }

    private List<JsonObject> say(String... lines) throws Exception {
        return say((tool, arguments) -> {
            asked.add(tool + " " + Json.write(arguments));
            return "{\"content\":[{\"type\":\"text\",\"text\":\"改行\\nと \\\"引用\\\"\"}]}";
        }, lines);
    }

    private static String request(Object id, String method, String params) { return "{\"jsonrpc\": \"2.0\", \"id\": " + id + ", \"method\": \"" + method + "\", \"params\": {" + params + "}}"; }

    private static String error(JsonObject answer) { return answer.getAsJsonObject("error").get("code").getAsInt() + " " + answer.getAsJsonObject("error").get("message").getAsString(); }

    @Test
    @DisplayName("新しい形: 名乗り合わずに、調べる・一覧・呼び出しができる。結果に、決まった欄が付く")
    void modernClients() throws Exception {
        List<JsonObject> answers = say(request("\"a\"", "server/discover", META), request(2, "tools/list", META), request(3, "tools/call", META + ", \"name\": \"pages\", \"arguments\": {\"n\": 1.50}"));
        assertEquals(3, answers.size());
        for (JsonObject answer : answers) {
            JsonObject result = answer.getAsJsonObject("result");
            assertEquals("complete", result.get("resultType").getAsString());
            assertEquals("9.9", result.getAsJsonObject("_meta").getAsJsonObject("io.modelcontextprotocol/serverInfo").get("version").getAsString());
        }
        JsonObject found = answers.get(0).getAsJsonObject("result"), list = answers.get(1).getAsJsonObject("result"), called = answers.get(2).getAsJsonObject("result");
        assertEquals("a", answers.get(0).get("id").getAsString());
        assertEquals("[\"2026-07-28\"]", found.get("supportedVersions").toString());
        assertTrue(found.getAsJsonObject("capabilities").has("tools"));
        for (JsonObject cached : List.of(found, list)) assertTrue(cached.get("ttlMs").getAsLong() > 0 && cached.get("cacheScope").getAsString().equals("public"));
        assertEquals("pages", list.getAsJsonArray("tools").get(0).getAsJsonObject().get("name").getAsString());
        assertEquals("改行\nと \"引用\"", called.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString());
        assertEquals(List.of("pages {\"n\":1.50}"), asked);
    }

    @Test
    @DisplayName("前の形: initialize で名乗り合う。知っている版ならその版、知らなければ一番新しい版で答える")
    void olderClients() throws Exception {
        List<JsonObject> answers = say(request(0, "initialize", "\"protocolVersion\": \"2025-06-18\", \"capabilities\": {}, \"clientInfo\": {\"name\": \"x\", \"version\": \"1\"}"),
                "{\"jsonrpc\": \"2.0\", \"method\": \"notifications/initialized\"}", request(1, "ping", ""), request(2, "tools/list", ""), request(3, "tools/call", "\"name\": \"pages\""));
        assertEquals(4, answers.size(), "知らせには答えない");
        JsonObject hello = answers.get(0).getAsJsonObject("result");
        assertEquals("2025-06-18 enderframelib-devtools Use them.", hello.get("protocolVersion").getAsString() + " " + hello.getAsJsonObject("serverInfo").get("name").getAsString() + " " + hello.get("instructions").getAsString());
        assertEquals("{}", answers.get(1).get("result").toString());
        assertEquals("[tools]", answers.get(2).getAsJsonObject("result").keySet().toString());
        assertEquals("[content]", answers.get(3).getAsJsonObject("result").keySet().toString());
        assertEquals("2025-11-25", say(request(0, "initialize", "\"protocolVersion\": \"1999-01-01\"")).getFirst().getAsJsonObject("result").get("protocolVersion").getAsString());
    }

    @Test
    @DisplayName("規格のエラーは、決まった番号で断る。ツールには頼まない")
    void protocolErrors() throws Exception {
        List<JsonObject> answers = say("{", "[]", "{\"id\": 1}", request(2, "tools/list", ""), request(3, "tools/list", "\"_meta\": {\"io.modelcontextprotocol/protocolVersion\": \"1900-01-01\"}"),
                request(4, "tools/list", "\"_meta\": {\"io.modelcontextprotocol/protocolVersion\": \"2026-07-28\"}"), request(5, "tools/call", META + ", \"name\": \"format_disk\""),
                request(6, "tools/call", META + ", \"name\": \"pages\", \"arguments\": [1]"), request(7, "ping", META), "{\"jsonrpc\": \"2.0\", \"id\": 8, \"result\": {}}");
        assertEquals(List.of("-32700 Parse error", "-32600 Invalid request", "-32600 Invalid request", "-32602 Missing _meta field: io.modelcontextprotocol/protocolVersion", "-32022 Unsupported protocol version",
                "-32602 Missing _meta field: io.modelcontextprotocol/clientCapabilities", "-32602 Unknown tool: format_disk", "-32602 \"arguments\" is not an object", "-32601 Method not found: ping"), answers.stream().map(McpServerTest::error).toList());
        assertTrue(answers.getFirst().get("id").isJsonNull());
        assertEquals("{\"supported\":[\"2026-07-28\"],\"requested\":\"1900-01-01\"}", sorted(answers.get(4).getAsJsonObject("error").getAsJsonObject("data")));
        assertEquals(List.of(), asked);
    }

    private static String sorted(JsonObject data) { return "{\"supported\":" + data.get("supported") + ",\"requested\":" + data.get("requested") + "}"; }

    @Test
    @DisplayName("ゲームが無ければ、ツールの失敗として、どうすればよいかを答える。つなぎは切れない")
    void saysWhenThereIsNoGame() throws Exception {
        GameLink link = new GameLink(Path.of("build", "no-such-game"), "9.9");
        List<JsonObject> answers = say(link::call, request(1, "tools/call", META + ", \"name\": \"pages\""), request(2, "tools/list", META));
        JsonObject called = answers.stream().filter(a -> a.get("id").getAsInt() == 1).findFirst().orElseThrow().getAsJsonObject("result");
        assertTrue(called.get("isError").getAsBoolean() && called.toString().contains("Minecraft is not running with the AI tools turned on in ") && called.toString().contains("/ef dev ai on"), called.toString());
        assertEquals(2, answers.size());
    }

    @Test
    @DisplayName("手引きは、ゲームが無くても、全文か 1 つの節で読める。無い節は、ある節の名前と一緒に断る（EF13-6）")
    void theGuideNeedsNoGame() throws Exception {
        String whole = Files.readString(Path.of("docs/ai-guide.md")).replace("\r\n", "\n"); // Windows の git が取り出した物は CRLF
        assertEquals(whole, McpMain.read(GuideTool.FILE).replace("\r\n", "\n"), "JAR に入る物");
        GuideTool guide = new GuideTool(whole, new GameLink(Path.of("build", "no-such-game"), "9.9")::call);
        assertEquals(whole, text(guide.call("guide", Map.of())));
        String css = text(guide.call("guide", Map.of("part", "css")));
        assertTrue(css.startsWith("## CSS\n") && css.contains("`scroll-snap-type`") && !css.contains("\n## "), css);
        JsonObject no = JsonParser.parseString(guide.call("guide", Map.of("part", "cooking"))).getAsJsonObject();
        assertTrue(no.get("isError").getAsBoolean() && no.toString().contains("Rules, Files, "), no.toString());
        assertThrows(GameLink.NoGame.class, () -> guide.call("pages", Map.of()));
        Map<?, ?> tool = (Map<?, ?>) ((List<?>) McpMain.tools().get("tools")).stream().filter(t -> ((Map<?, ?>) t).get("name").equals("guide")).findFirst().orElseThrow();
        assertEquals(guide.names(), ((Map<?, ?>) ((Map<?, ?>) ((Map<?, ?>) tool.get("inputSchema")).get("properties")).get("part")).get("enum"), "一覧に書いた節の名前");
    }

    private static String text(String answer) { return JsonParser.parseString(answer).getAsJsonObject().getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString(); }

    @Test
    @DisplayName("取り消された要求には、もう何も送らない")
    void cancelled() throws Exception {
        CountDownLatch read = new CountDownLatch(1);
        McpServer.Tools slow = (tool, arguments) -> {
            try {
                read.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            return "{\"content\":[]}";
        };
        List<String> sent = Collections.synchronizedList(new ArrayList<>());
        BufferedReader in = new BufferedReader(new StringReader(String.join("\n", request(1, "tools/call", META + ", \"name\": \"pages\""), request(2, "tools/call", META + ", \"name\": \"pages\""),
                "{\"jsonrpc\": \"2.0\", \"method\": \"notifications/cancelled\", \"params\": {\"requestId\": 1}}"))) {
            @Override
            public String readLine() throws IOException {
                String line = super.readLine();
                if (line == null) read.countDown();
                return line;
            }
        };
        new McpServer(slow, "9.9", "", List.of(Map.of("name", "pages")), sent::add).serve(in);
        assertEquals(1, sent.size());
        assertTrue(sent.getFirst().contains("\"id\":2"), sent.toString());
    }

    @Test
    @DisplayName("JSON: 読んで書くと同じ意味に戻り、壊れたものと深すぎる入れ子は断る")
    void json() {
        String text = "{\"a\":[1,-2.5e3,true,false,null,\"\\u00e9\\n\\\"\\\\\"],\"b\":{\"c\":{}},\"n\":12345678901234567890}";
        assertEquals(JsonParser.parseString(text), JsonParser.parseString(Json.write(Json.read(text))));
        assertNull(Json.read(" null "));
        assertEquals("\"\\ud83d\"", Json.write("\ud83d"), "片方だけの字");
        for (String bad : List.of("", "{", "{\"a\"}", "[1,]", "01", "tru", "\"\\x\"", "\"\\u12\"", "\"a", "1 2", "{a:1}", "+1", "NaN", "[".repeat(5000))) assertThrows(IllegalArgumentException.class, () -> Json.read(bad), bad);
    }

    @Test
    @DisplayName("ゲームの外で動く側は、JDK だけを使う（java -jar で動かすとき、ほかの JAR は無い）")
    void needsOnlyTheJdk() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/devtools/java/com/nishiyu/enderframelib/devtools/mcp"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String code = Files.readString(file);
                assertEquals(List.of(), Pattern.compile("(?m)^import (?:static )?(?!java\\.)[\\w.]+").matcher(code).results().map(m -> m.group()).toList(), file.toString());
                assertFalse(code.contains("System.out"), file + ": 標準出力には、規格の物だけ");
            }
        }
    }
}
