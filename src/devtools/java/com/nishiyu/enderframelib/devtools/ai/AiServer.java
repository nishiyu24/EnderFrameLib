package com.nishiyu.enderframelib.devtools.ai;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.mcp.GameLink;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import org.jetbrains.annotations.Nullable;

/**
 * AI のツールのつなぎ口（ゲームの側）。この PC の中からだけつながり、ポートは空いている所、合言葉は起動ごとに作る。合言葉を 1 行目に送らない相手（Web のページの
 * HTTP など）には、何も答えずに切る。ツールは一度に 1 つだけ動かし、間を {@link #GAP_MS} 空ける（1 tick に 10 まで）。
 */
final class AiServer implements AutoCloseable {
    private static final int MOST_CONNECTIONS = 4, MOST_HELLO = 256, MOST_REQUEST = 1 << 20, HELLO_MS = 2000, GAP_MS = 5;

    private final ServerSocket socket;
    private final byte[] hello;
    private final Path file;
    private final BiFunction<String, JsonObject, JsonObject> tools;
    /** 最後の相手が離れたときに呼ぶ。 */
    private final Runnable left;
    /** 合言葉の合った相手。 */
    private final Set<Socket> joined = ConcurrentHashMap.newKeySet();
    /** 開いている全てのつなぎ。 */
    private final Set<Socket> open = ConcurrentHashMap.newKeySet();
    private final Object turn = new Object();

    /**
     * @param game  つなぎ先のファイルを置く、ゲームのフォルダー
     * @param tools ツールの名前と引数から、答え
     */
    AiServer(Path game, String version, BiFunction<String, JsonObject, JsonObject> tools, Runnable left) throws IOException {
        this.tools = tools;
        this.left = left;
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        String word = HexFormat.of().formatHex(secret);
        hello = (GameLink.HELLO + word).getBytes(StandardCharsets.UTF_8);
        socket = new ServerSocket(0, MOST_CONNECTIONS, loopback());
        file = game.resolve(GameLink.FILE);
        try {
            writeLink("port=" + socket.getLocalPort() + "\nword=" + word + "\nversion=" + version + "\n");
        } catch (IOException e) {
            socket.close();
            throw e;
        }
        thread("enderframe-ai", this::listen);
    }

    private static InetAddress loopback() throws UnknownHostException { return InetAddress.getByAddress(new byte[] {127, 0, 0, 1}); }

    /** 本人だけが読める形で書く（Windows では、置いたフォルダーの決まりに従う）。 */
    private void writeLink(String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.deleteIfExists(file);
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        Files.writeString(file, text);
    }

    int port() { return socket.getLocalPort(); }

    /** 合言葉の合った相手の数。 */
    int connected() { return joined.size(); }

    private static void thread(String name, Runnable run) { Thread.ofPlatform().daemon().name(name).start(run); }

    private void listen() {
        while (!socket.isClosed()) {
            try {
                Socket one = socket.accept();
                if (open.size() >= MOST_CONNECTIONS) one.close();
                else {
                    open.add(one);
                    thread("enderframe-ai-link", () -> serve(one));
                }
            } catch (IOException e) {
                if (!socket.isClosed()) DevTools.LOGGER.warn("a connection of the AI tools failed", e);
            }
        }
    }

    private void serve(Socket one) {
        try (one) {
            one.setSoTimeout(HELLO_MS);
            InputStream in = new BufferedInputStream(one.getInputStream());
            OutputStream out = one.getOutputStream();
            byte[] first = line(in, MOST_HELLO);
            if (first == null || !MessageDigest.isEqual(first, hello)) return;
            one.setSoTimeout(0);
            joined.add(one);
            DevTools.LOGGER.info("AI tools connected");
            write(out, GameLink.WELCOME);
            for (byte[] request = line(in, MOST_REQUEST); request != null; request = line(in, MOST_REQUEST)) write(out, answer(new String(request, StandardCharsets.UTF_8)).toString());
        } catch (IOException e) {
            // 相手が切った
        } finally {
            open.remove(one);
            if (joined.remove(one)) {
                DevTools.LOGGER.info("AI tools disconnected");
                if (joined.isEmpty()) left.run();
            }
        }
    }

    private JsonObject answer(String request) {
        try {
            JsonObject read = JsonParser.parseString(request).getAsJsonObject();
            String tool = read.get("tool").getAsString();
            JsonObject arguments = read.getAsJsonObject("arguments");
            synchronized (turn) {
                JsonObject answer = tools.apply(tool, arguments);
                Thread.sleep(GAP_MS);
                return answer;
            }
        } catch (JsonParseException | IllegalStateException | NullPointerException | ClassCastException e) {
            return AiAnswer.wrong("The game could not read the request").json();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return AiAnswer.wrong("The game is closing").json();
        }
    }

    /** 改行までの 1 行（改行は除く）。終わったか、{@code most} より長ければ null。 */
    private static byte @Nullable [] line(InputStream in, int most) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        for (int c = in.read(); c >= 0; c = in.read()) {
            if (c == '\n') return line.toByteArray();
            if (line.size() == most) return null;
            line.write(c);
        }
        return null;
    }

    private static void write(OutputStream out, String line) throws IOException {
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    @Override
    public void close() {
        try {
            Files.deleteIfExists(file);
            socket.close();
            for (Socket one : open) one.close();
        } catch (IOException e) {
            DevTools.LOGGER.warn("the AI tools could not be closed cleanly", e);
        }
    }
}
