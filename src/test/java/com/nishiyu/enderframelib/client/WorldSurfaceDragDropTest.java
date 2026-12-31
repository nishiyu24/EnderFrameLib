package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.bulixengine.web.DragEvent;
import io.github.bulixengine.web.Event;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * ワールドに貼った面への入力（照準の押下・押したままの移動・離す。{@code WorldSurfaceInput} が使う {@link ClientScreenInteractionManager} の口）で、
 * ページのドラッグ＆ドロップ（{@code dragstart} → {@code dragover} → {@code drop} → {@code dragend}）が最後まで届く（ブロックのサンプルを面で試すときの
 * 経路）。
 */
public class WorldSurfaceDragDropTest {

    @Test
    void aDragOnTheWorldSurfaceDropsOnTheZoneUnderTheCrosshair() {
        String html = "<div id=src draggable=true style='width:80px;height:30px'>block</div>"
                + "<div id=zone style='margin-top:40px;width:200px;height:80px'></div>";
        try (UiEventFixture world = new UiEventFixture("drag-drop-world")) {
            world.load(html);
            world.record(world.node("src"), "src", "dragstart", "dragend");
            world.record(world.node("zone"), "zone", "drop");
            world.node("zone").addEventListener("dragover", (Event e) -> e.preventDefault());
            world.node("zone").addEventListener("drop", (Event e) -> {
                world.log().add("data:" + ((DragEvent) e).getDataTransfer().getData("text/plain"));
                e.preventDefault();
            });
            world.node("src").addEventListener("dragstart", (Event e) -> ((DragEvent) e).getDataTransfer().setData("text/plain", "move 30"));

            String id = world.sessionId();
            double[] from = world.center("src");
            double[] to = world.center("zone");
            world.hoverAt(from);
            ClientScreenInteractionManager.handleClick(id, from[0], from[1], UiEventFixture.MC_LEFT);
            for (int i = 1; i <= 6; i++) { // 照準を少しずつ動かす（tick ごとの押したままの移動）
                double x = from[0] + (to[0] - from[0]) * i / 6, y = from[1] + (to[1] - from[1]) * i / 6;
                ClientScreenInteractionManager.handleDrag(id, x, y);
                world.step();
            }
            ClientScreenInteractionManager.handleRelease(id, to[0], to[1], UiEventFixture.MC_LEFT);
            world.step();

            assertEquals(List.of("src:dragstart", "zone:drop", "data:move 30", "src:dragend"),
                    world.log().stream().filter(s -> !s.startsWith("action:")).toList());
        }
    }
}
