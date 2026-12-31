package com.nishiyu.enderframelib.devtools.mcp;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

/**
 * 動いているゲームへのつなぎ。ゲームは、AI のツールを許している間だけ、自分のフォルダーの {@link #FILE} に、空いていたポートと、その起動だけの合言葉を
 * 書く。それを読める者（本人の PC の、そのフォルダーを開ける人）だけがつながる。呼ぶたびにファイルを見るので、ゲームを起動し直しても、つなぎ直す。
 */
public final class GameLink {
    /** つなぎ先を書くファイル（ゲームのフォルダーから）。 */
    public static final String FILE = "enderframelib/ai-link.properties";
    /** 1 行目に送る、挨拶の始まり。続けて、合言葉と版。 */
    public static final String HELLO = "enderframelib-ai ";
    /** 挨拶への答え。 */
    public static final String WELCOME = "ok";

    /** 頼めなかった。文は、AI に見せる。 */
    static final class NoGame extends Exception {
        NoGame(String why) { super(why); }
    }

    private final Path game;
    private final String version;
    private Socket socket;
    private BufferedReader in;
    private BufferedWriter out;
    /** 今のつなぎの、ポートと合言葉。 */
    private String joined = "";

    GameLink(Path game, String version) {
        this.game = game;
        this.version = version;
    }

    /** ゲームにツール {@code tool} を頼み、答え（MCP のツールの結果。JSON の 1 行）を待つ。 */
    synchronized String call(String tool, Object arguments) throws NoGame {
        join();
        try {
            out.write(Json.write(Map.of("tool", tool, "arguments", arguments)));
            out.write('\n');
            out.flush();
            String answer = in.readLine();
            if (answer != null) return answer;
        } catch (IOException e) {
            // 下で知らせる
        }
        leave();
        throw new NoGame("The game closed the connection before it answered. It may have stopped, or the AI tools were turned off. Call \"pages\" to see if it is back.");
    }

    private void join() throws NoGame {
        Properties link = new Properties();
        try (Reader file = Files.newBufferedReader(game.resolve(FILE))) {
            link.load(file);
        } catch (IOException | IllegalArgumentException e) {
            leave();
            throw away();
        }
        String port = link.getProperty("port", ""), word = link.getProperty("word", ""), theirs = link.getProperty("version", "");
        if (socket != null && joined.equals(port + word)) return;
        leave();
        if (!theirs.equals(version)) throw new NoGame("The game runs EnderFrameLib DevTools " + theirs + ", but this program is " + version + ". Type /ef dev ai in the game and use the settings that it shows.");
        try {
            socket = new Socket();
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), Integer.parseInt(port)), 2000);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            out.write(HELLO + word + "\n");
            out.flush();
            if (!WELCOME.equals(in.readLine())) throw new IOException("refused");
            joined = port + word;
        } catch (IOException | IllegalArgumentException e) { // 落ちたゲームの、古いファイル
            leave();
            throw away();
        }
    }

    private NoGame away() {
        return new NoGame("Minecraft is not running with the AI tools turned on in " + game.toAbsolutePath().normalize() + ". Ask the user to start the game there and type /ef dev ai on.");
    }

    private void leave() {
        joined = "";
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException e) {
            // もう閉じている
        }
        socket = null;
    }
}
