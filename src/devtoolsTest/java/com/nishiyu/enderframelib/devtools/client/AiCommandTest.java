package com.nishiyu.enderframelib.devtools.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** AI のツールにコピーする設定（EF13-8）。 */
class AiCommandTest {
    @Test
    @DisplayName("設定は、空白や \\ のある場所でも、そのまま読める JSON になる")
    void settingsAreJson() {
        Path java = Path.of("My Java", "bin", "java");
        JsonObject server = JsonParser.parseString(AiCommand.settings(java, List.of("-jar", "a\\b c.jar"), Path.of("some where"))).getAsJsonObject().getAsJsonObject("mcpServers").getAsJsonObject("enderframelib");
        assertEquals(java.toString(), server.get("command").getAsString());
        assertEquals("[\"-jar\",\"a\\\\b c.jar\",\"--game\"]", server.getAsJsonArray("args").asList().subList(0, 3).toString().replace(", ", ","));
        assertEquals(Path.of("some where").toAbsolutePath().toString(), server.getAsJsonArray("args").get(3).getAsString());
    }
}
