package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.bulixengine.web.DataTransfer;
import io.github.bulixengine.web.DragEvent;
import io.github.bulixengine.web.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * OS から Minecraft の窓へ落としたファイル（{@code Screen#onFilesDrop}）が、ページのドラッグ＆ドロップ（{@code dragenter} → {@code dragover} →
 * {@code drop}。中身は {@code drop} で読む）として届く（M6f-3G。受けない所へ落とせば {@code dragleave}）。
 */
public class SessionFileDropTest {
    private static final String ID = "file_drop";

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(ID);
    }

    @Test
    void filesDroppedOnTheWindowReachTheZoneUnderTheMouse(@TempDir Path dir) throws IOException {
        Path a = Files.writeString(dir.resolve("square.txt"), "move 60\n", StandardCharsets.UTF_8);
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml("<body style='margin:0'><div id=zone style='width:100px;height:50px'></div></body>", 200, 100);
        s.requestTick(16, null);
        List<String> log = new ArrayList<>();
        s.post(() -> {
            var zone = s.dom().getElementById("zone");
            zone.addEventListener("dragenter", e -> e.preventDefault());
            zone.addEventListener("dragover", e -> {
                DataTransfer dt = ((DragEvent) e).getDataTransfer();
                log.add("over " + dt.getTypes() + " " + dt.getFiles().getLength());
                e.preventDefault();
            });
            zone.addEventListener("dragleave", e -> log.add("leave"));
            zone.addEventListener("drop", e -> {
                File f = ((DragEvent) e).getDataTransfer().getFiles().item(0);
                f.text().thenAccept(t -> log.add("drop " + f.getName() + " " + t.strip()));
                e.preventDefault();
            });
        });
        s.requestTick(32, null);

        s.input().dropFiles(20, 20, List.of(a));
        s.requestTick(48, null);
        assertEquals(List.of("over [Files] 0", "drop square.txt move 60"), log, "保護の段階では中身を見せず、drop で読む");

        log.clear();
        s.input().dropFiles(150, 80, List.of(a)); // 受け手の外
        s.requestTick(64, null);
        assertEquals(List.of(), log);
    }
}
