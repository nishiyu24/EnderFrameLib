package com.nishiyu.enderframelib.devtools.mcp;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * MCP の規格のうち、ツールの一覧と呼び出し（標準入出力。1 行に 1 つの JSON）。要求ごとに版を名乗る新しい形（{@link #MODERN}）と、初めに
 * {@code initialize} で名乗り合う前の形（{@link #LEGACY}）の、両方に答える。
 */
final class McpServer {
    static final String MODERN = "2026-07-28";
    /** 新しい順。 */
    static final List<String> LEGACY = List.of("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05");

    private static final String META = "io.modelcontextprotocol/";
    private static final int NOT_JSON = -32700, NOT_A_REQUEST = -32600, NO_METHOD = -32601, BAD_PARAMS = -32602, NO_VERSION = -32022;
    private static final long KEEP_MS = 3_600_000;

    /** ツールを頼む先。 */
    interface Tools {
        /** 答えは、ツールの結果（JSON の 1 行）。 */
        String call(String tool, Object arguments) throws GameLink.NoGame;
    }

    /** 規格のエラー（ツールの失敗ではない）。 */
    private static final class Refused extends Exception {
        final int code;
        final Object data;

        Refused(int code, String message, Object data) {
            super(message);
            this.code = code;
            this.data = data;
        }
    }

    private final Tools tools;
    private final String version, instructions;
    private final List<?> list;
    private final Consumer<String> out;
    /** ツールは 1 つずつ頼む（取り消しは、その間も読む）。 */
    private final ExecutorService calls = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("calls").factory());
    /** 答えを待っている要求の {@code id}。取り消されたものは、ここから消える。 */
    private final Set<Object> waiting = ConcurrentHashMap.newKeySet();
    /** 前の形のツールが名乗ったか。 */
    private volatile boolean legacy;

    /**
     * @param list ツールの一覧（{@code tools/list} の {@code tools}）
     * @param out  1 行を送る口
     */
    McpServer(Tools tools, String version, String instructions, List<?> list, Consumer<String> out) {
        this.tools = tools;
        this.version = version;
        this.instructions = instructions;
        this.list = list;
        this.out = out;
    }

    /** 相手が閉じるまで答える。 */
    void serve(BufferedReader in) throws IOException, InterruptedException {
        for (String line = in.readLine(); line != null; line = in.readLine()) if (!line.isBlank()) read(line);
        calls.shutdown();
        calls.awaitTermination(1, TimeUnit.SECONDS);
    }

    private void read(String line) {
        Object read;
        try {
            read = Json.read(line);
        } catch (IllegalArgumentException e) {
            fail(null, new Refused(NOT_JSON, "Parse error", null));
            return;
        }
        if (!(read instanceof Map<?, ?> message)) {
            fail(null, new Refused(NOT_A_REQUEST, "Invalid request", null));
            return;
        }
        if (!(message.get("method") instanceof String method)) {
            if (!message.containsKey("result") && !message.containsKey("error")) fail(message.get("id"), new Refused(NOT_A_REQUEST, "Invalid request", null));
            return;
        }
        Map<?, ?> params = message.get("params") instanceof Map<?, ?> p ? p : Map.of();
        if (!message.containsKey("id")) { // 知らせ。答えない
            if (method.equals("notifications/cancelled") && params.get("requestId") != null) waiting.remove(params.get("requestId"));
            return;
        }
        Object id = message.get("id");
        try {
            answer(id, method, params);
        } catch (Refused e) {
            fail(id, e);
        }
    }

    private void answer(Object id, String method, Map<?, ?> params) throws Refused {
        if (method.equals("initialize")) {
            legacy = true;
            Object wanted = params.get("protocolVersion");
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("protocolVersion", wanted instanceof String v && LEGACY.contains(v) ? v : LEGACY.getFirst());
            result.put("capabilities", Map.of("tools", Map.of()));
            result.put("serverInfo", us());
            result.put("instructions", instructions);
            done(id, Json.write(result));
            return;
        }
        boolean modern = !legacy || params.get("_meta") instanceof Map<?, ?> meta && meta.containsKey(META + "protocolVersion");
        if (modern) checkVersion(params);
        else if (method.equals("ping")) {
            done(id, "{}");
            return;
        }
        switch (method) {
            case "server/discover" -> done(id, Json.write(complete(Map.of("supportedVersions", List.of(MODERN), "capabilities", Map.of("tools", Map.of()), "instructions", instructions, "ttlMs", KEEP_MS, "cacheScope", "public"))));
            case "tools/list" -> done(id, Json.write(modern ? complete(Map.of("tools", list, "ttlMs", KEEP_MS, "cacheScope", "public")) : Map.of("tools", list)));
            case "tools/call" -> call(id, params, modern);
            default -> throw new Refused(NO_METHOD, "Method not found: " + method, null);
        }
    }

    private static void checkVersion(Map<?, ?> params) throws Refused {
        Map<?, ?> meta = params.get("_meta") instanceof Map<?, ?> m ? m : Map.of();
        if (!(meta.get(META + "protocolVersion") instanceof String asked)) throw new Refused(BAD_PARAMS, "Missing _meta field: " + META + "protocolVersion", Map.of("supported", List.of(MODERN)));
        if (!asked.equals(MODERN)) throw new Refused(NO_VERSION, "Unsupported protocol version", Map.of("supported", List.of(MODERN), "requested", asked));
        if (!(meta.get(META + "clientCapabilities") instanceof Map)) throw new Refused(BAD_PARAMS, "Missing _meta field: " + META + "clientCapabilities", null);
    }

    private void call(Object id, Map<?, ?> params, boolean modern) throws Refused {
        if (!(params.get("name") instanceof String name) || list.stream().noneMatch(t -> t instanceof Map<?, ?> tool && name.equals(tool.get("name")))) {
            throw new Refused(BAD_PARAMS, "Unknown tool: " + params.get("name"), null);
        }
        Object arguments = params.get("arguments") == null ? Map.of() : params.get("arguments");
        if (!(arguments instanceof Map)) throw new Refused(BAD_PARAMS, "\"arguments\" is not an object", null);
        if (id != null) waiting.add(id);
        calls.execute(() -> {
            if (id != null && !waiting.contains(id)) return; // 始める前に、取り消された
            Map<?, ?> result;
            try {
                result = (Map<?, ?>) Json.read(tools.call(name, arguments));
            } catch (GameLink.NoGame e) {
                result = Map.of("content", List.of(Map.of("type", "text", "text", e.getMessage())), "isError", true);
            } catch (RuntimeException e) {
                result = Map.of("content", List.of(Map.of("type", "text", "text", "The answer of the game could not be read: " + e)), "isError", true);
            }
            if (id == null || waiting.remove(id)) done(id, Json.write(modern ? complete(result) : result));
        });
    }

    private Map<String, Object> us() { return Map.of("name", "enderframelib-devtools", "title", "EnderFrameLib DevTools", "version", version); }

    /** 新しい形の結果に要る欄を足す。 */
    private Map<String, Object> complete(Map<?, ?> result) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("resultType", "complete");
        result.forEach((key, value) -> out.put(String.valueOf(key), value));
        out.put("_meta", Map.of(META + "serverInfo", us()));
        return out;
    }

    private void done(Object id, String result) { send("{\"jsonrpc\":\"2.0\",\"id\":" + Json.write(id) + ",\"result\":" + result + "}"); }

    private void fail(Object id, Refused why) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", why.code);
        error.put("message", why.getMessage());
        if (why.data != null) error.put("data", why.data);
        send("{\"jsonrpc\":\"2.0\",\"id\":" + Json.write(id) + ",\"error\":" + Json.write(error) + "}");
    }

    private synchronized void send(String line) { out.accept(line); }
}
