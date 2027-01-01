package com.nishiyu.enderframelib.devtools.mcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ツール {@code guide}: ページの作り方の手引き（{@code docs/ai-guide.md}）を、全文か 1 つの節で返す（EF13-6）。ほかのツールと違って、ゲームの外で
 * 答えるので、ゲームが動いていなくても読める。
 */
final class GuideTool implements McpServer.Tools {
    static final String NAME = "guide";
    /** 手引き。ビルドのときに {@code docs/ai-guide.md} から入れる。 */
    static final String FILE = "/assets/enderframelib_devtools/mcp/guide.md";

    private final String whole;
    private final McpServer.Tools game;
    /** 節の名前（{@code ## } の見出し）→ 見出しから次の見出しの前まで。 */
    private final Map<String, String> parts = new LinkedHashMap<>();

    /** @param game ほかのツールを頼む先 */
    GuideTool(String whole, McpServer.Tools game) {
        this.whole = whole;
        this.game = game;
        for (String part : whole.split("(?m)^(?=## )")) if (part.startsWith("## ")) parts.put(part.substring(3, part.indexOf('\n')).strip(), part.strip());
    }

    List<String> names() { return new ArrayList<>(parts.keySet()); }

    @Override
    public String call(String tool, Object arguments) throws GameLink.NoGame {
        if (!tool.equals(NAME)) return game.call(tool, arguments);
        Object wanted = arguments instanceof Map<?, ?> given ? given.get("part") : null;
        if (wanted == null) return Json.write(Map.of("content", List.of(text(whole))));
        for (Map.Entry<String, String> part : parts.entrySet()) if (part.getKey().equalsIgnoreCase(wanted.toString().strip())) return Json.write(Map.of("content", List.of(text(part.getValue()))));
        return Json.write(Map.of("content", List.of(text("The guide has no part \"" + wanted + "\". Its parts: " + String.join(", ", parts.keySet()) + ".")), "isError", true));
    }

    private static Map<String, String> text(String text) { return Map.of("type", "text", "text", text); }
}
