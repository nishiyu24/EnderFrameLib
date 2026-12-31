package com.nishiyu.enderframelib.devtools.ai;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nishiyu.enderframelib.devtools.mcp.GameLink;
import com.nishiyu.enderframelib.devtools.mcp.McpMain;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** AI のツールのつなぎ口（EF13-8）。ゲームの外の側は、配るときと同じく、別の Java で {@link McpMain} を動かす。 */
class AiServerTest {
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private final CountDownLatch left = new CountDownLatch(1);
    @TempDir Path game;
    private AiServer server;

    private AiServer open() throws IOException {
        return new AiServer(game, McpMain.version(), (tool, arguments) -> {
            asked.add(tool + " " + arguments);
            return AiAnswer.of("こんにちは " + tool).json();
        }, left::countDown);
    }

    @BeforeEach
    void start() throws IOException { server = open(); }

    @AfterEach
    void stop() { server.close(); }

    private String word() throws IOException {
        Properties link = new Properties();
        try (Reader in = Files.newBufferedReader(game.resolve(GameLink.FILE))) {
            link.load(in);
        }
        return link.getProperty("word");
    }

    /** {@code first} を送って返ってきた全て。 */
    private byte[] say(String first) throws IOException {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), server.port())) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(first.getBytes(StandardCharsets.UTF_8));
            socket.getOutputStream().flush();
            return socket.getInputStream().readAllBytes();
        } catch (java.net.SocketException e) {
            return new byte[0]; // 読まずに切られた
        }
    }

    @Test
    @DisplayName("合言葉が違う相手と、Web のページからの HTTP には、何も答えずに切る。ツールは動かない")
    void refusesStrangers() throws IOException {
        String call = "{\"tool\": \"pages\", \"arguments\": {}}\n";
        for (String first : List.of("enderframelib-ai " + "0".repeat(64) + "\n" + call, "enderframelib-ai \n" + call, call, word() + "\n" + call,
                "POST / HTTP/1.1\r\nHost: localhost\r\nOrigin: https://example.com\r\nContent-Type: text/plain\r\n\r\nenderframelib-ai " + word() + "\n" + call,
                "GET /?enderframelib-ai%20" + word() + " HTTP/1.1\r\n\r\n", "x".repeat(100_000))) {
            assertArrayEquals(new byte[0], say(first), first.substring(0, Math.min(60, first.length())));
        }
        assertEquals(List.of(), asked);
        assertEquals(0, server.connected());
    }

    @Test
    @DisplayName("この PC の外からは、つながらない")
    void listensOnlyOnThisComputer() throws IOException {
        for (NetworkInterface each : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            for (InetAddress address : Collections.list(each.getInetAddresses())) {
                if (address.isLoopbackAddress() || !each.isUp()) continue;
                boolean reached;
                try (Socket socket = new Socket()) {
                    socket.connect(new java.net.InetSocketAddress(address, server.port()), 200);
                    reached = true;
                } catch (IOException e) {
                    reached = false;
                }
                assertFalse(reached, address.toString());
            }
        }
    }

    @Test
    @DisplayName("開くたびに合言葉が替わり、閉じるとファイルが消える")
    void everyStartHasItsOwnWord() throws IOException {
        String first = word();
        assertTrue(first.matches("[0-9a-f]{64}"));
        server.close();
        assertFalse(Files.exists(game.resolve(GameLink.FILE)));
        server = open();
        assertNotEquals(first, word());
    }

    @Test
    @DisplayName("別の Java の McpMain からつながり、ゲームを起動し直しても、そのままつなぎ直す")
    void worksWithTheRealProgram() throws Exception {
        Process program = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                Path.of("build/classes/java/devtools").toAbsolutePath() + java.io.File.pathSeparator + Path.of("build/resources/devtools").toAbsolutePath(), McpMain.class.getName(), "--game", game.toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (BufferedWriter out = new BufferedWriter(new OutputStreamWriter(program.getOutputStream(), StandardCharsets.UTF_8));
             BufferedReader in = new BufferedReader(new InputStreamReader(program.getInputStream(), StandardCharsets.UTF_8))) {
            assertEquals("こんにちは pages", text(call(out, in, 1)));
            assertEquals(1, server.connected());
            server.close();
            assertTrue(text(call(out, in, 2)).startsWith("Minecraft is not running"), "ゲームを閉じた");
            server = open();
            assertEquals("こんにちは pages", text(call(out, in, 3)));
            assertEquals(List.of("pages {\"page\":\"é\"}", "pages {\"page\":\"é\"}"), asked);
            out.close(); // 標準入力が閉じたら、終わる
            assertTrue(program.waitFor(5, TimeUnit.SECONDS));
            assertTrue(left.await(5, TimeUnit.SECONDS), "離れたことが分かる");
        } finally {
            program.destroyForcibly();
        }
    }

    private static JsonObject call(BufferedWriter out, BufferedReader in, int id) throws IOException {
        out.write("{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"tools/call\",\"params\":{\"_meta\":{\"io.modelcontextprotocol/protocolVersion\":\"2026-07-28\",\"io.modelcontextprotocol/clientCapabilities\":{}},\"name\":\"pages\",\"arguments\":{\"page\":\"é\"}}}\n");
        out.flush();
        return JsonParser.parseString(in.readLine()).getAsJsonObject().getAsJsonObject("result");
    }

    private static String text(JsonObject result) { return result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString(); }
}
