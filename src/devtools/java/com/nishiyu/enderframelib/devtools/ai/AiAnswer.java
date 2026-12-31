package com.nishiyu.enderframelib.devtools.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.nishiyu.enderframelib.devtools.page.Picture;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** ツールの答え 1 つ（MCP の {@code content}）。 */
final class AiAnswer {
    /** 1 回に返す文字の上限。 */
    static final int MOST_TEXT = 60_000;

    private final StringBuilder text = new StringBuilder();
    private final List<Picture> pictures = new ArrayList<>();
    private boolean wrong;

    static AiAnswer of(String line) { return new AiAnswer().line(line); }

    /** 頼まれたことが、できなかった。 */
    static AiAnswer wrong(String why) {
        AiAnswer answer = of(why);
        answer.wrong = true;
        return answer;
    }

    /** 途中で、できなくなった。 */
    AiAnswer failed() {
        wrong = true;
        return this;
    }

    AiAnswer line(String line) {
        if (text.length() < MOST_TEXT) text.append(text.isEmpty() ? "" : "\n").append(line);
        return this;
    }

    AiAnswer picture(Picture picture) {
        pictures.add(picture);
        return this;
    }

    JsonObject json() {
        JsonArray content = new JsonArray();
        content.add(part("text", "text", text.length() <= MOST_TEXT ? text.toString() : text.substring(0, MOST_TEXT) + "\n… (cut: ask for a smaller part)"));
        for (Picture picture : pictures) {
            try {
                JsonObject part = part("image", "data", Base64.getEncoder().encodeToString(picture.png()));
                part.addProperty("mimeType", "image/png");
                content.add(part);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        JsonObject result = new JsonObject();
        result.add("content", content);
        if (wrong) result.addProperty("isError", true);
        return result;
    }

    private static JsonObject part(String type, String name, String value) {
        JsonObject part = new JsonObject();
        part.addProperty("type", type);
        part.addProperty(name, value);
        return part;
    }
}
