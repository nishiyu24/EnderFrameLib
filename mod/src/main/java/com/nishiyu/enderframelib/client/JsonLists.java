package com.nishiyu.enderframelib.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * HUD の雛形の {@code data-list} の JSON を行の並びへ解く（{@link com.nishiyu.enderframelib.dom.HudTemplate}。M6f-7D でエンジンの差し込み口
 * {@code HostServices#jsonListParser} から MOD へ戻した）。オブジェクトは鍵ごとに {@code _key}・{@code _value} の行、配列は要素ごとの行
 * （オブジェクトの要素は単純な値の欄を足し、{@code _value} に JSON の文を入れる）。
 */
final class JsonLists {
    private JsonLists() {}

    /** 行の並び（解けなければ空）。 */
    static List<Map<String, String>> parse(String json) {
        List<Map<String, String>> rows = new ArrayList<>();
        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(json);
        } catch (JsonParseException e) {
            return rows;
        }
        if (parsed.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : parsed.getAsJsonObject().entrySet()) {
                if (!e.getValue().isJsonPrimitive()) continue;
                rows.add(Map.of("_key", e.getKey(), "_value", e.getValue().getAsString()));
            }
        } else if (parsed.isJsonArray()) {
            int index = 0;
            for (JsonElement el : parsed.getAsJsonArray()) {
                Map<String, String> row = new HashMap<>();
                row.put("_key", String.valueOf(index++));
                if (el.isJsonPrimitive()) {
                    row.put("_value", el.getAsString());
                } else if (el.isJsonObject()) {
                    for (Map.Entry<String, JsonElement> f : el.getAsJsonObject().entrySet()) {
                        if (f.getValue().isJsonPrimitive()) row.put(f.getKey(), f.getValue().getAsString());
                    }
                    row.put("_value", el.toString());
                } else {
                    continue;
                }
                rows.add(row);
            }
        }
        return rows;
    }
}
