package com.nishiyu.enderframelib.devtools.mcp;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * {@code java -jar enderframelib_devtools-<版>.jar --game <ゲームのフォルダー>}。AI のツールが動かし、標準入出力で話す（{@link McpServer}）。
 * ゲームは起動しない。ゲームを閉じても動き続け、次に起動したゲームにつなぎ直す（{@link GameLink}）。
 */
public final class McpMain {
    /** ツールの一覧と、使い方の文。ゲームの側は {@code tools} の {@code name} で引く（{@code guide} だけは、ここで答える）。 */
    static final String TOOLS = "/assets/enderframelib_devtools/mcp/tools.json";

    private McpMain() {}

    public static void main(String[] args) throws IOException, InterruptedException {
        if (args.length != 0 && !(args.length == 2 && args[0].equals("--game"))) {
            System.err.println("Usage: java -jar enderframelib_devtools-<version>.jar --game <game folder>");
            System.err.println("This connects AI tools (MCP) to a running game. To put DevTools into a game, copy the file into its mods folder.");
            System.exit(2);
        }
        PrintStream out = new PrintStream(new FileOutputStream(FileDescriptor.out), false, StandardCharsets.UTF_8);
        System.setOut(System.err); // 標準出力には、規格の物だけを書く
        Map<?, ?> file = tools();
        String version = version();
        GameLink game = new GameLink(Path.of(args.length == 0 ? "" : args[1]), version);
        new McpServer(new GuideTool(read(GuideTool.FILE), game::call), version, String.valueOf(file.get("instructions")), (List<?>) file.get("tools"), line -> {
            out.print(line + "\n");
            out.flush();
        }).serve(new BufferedReader(new InputStreamReader(new FileInputStream(FileDescriptor.in), StandardCharsets.UTF_8)));
    }

    /** この DevTools の版。 */
    public static String version() throws IOException { return String.valueOf(tools().get("version")); }

    static Map<?, ?> tools() throws IOException { return (Map<?, ?>) Json.read(read(TOOLS)); }

    /** この JAR の中のファイル。 */
    static String read(String name) throws IOException {
        try (InputStream in = McpMain.class.getResourceAsStream(name)) {
            if (in == null) throw new IOException("not in this JAR: " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
