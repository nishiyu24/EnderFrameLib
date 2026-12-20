package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.HostInput;
import io.github.bulixengine.host.MouseButton;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLElement;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MOD の動作名と転送の宣言（M6f-7D でエンジンの内部の経路から MOD の {@link DocumentActions} へ移した）を、公開のビューと入力で確かめる。
 * 動作名・転送・押下の順と中身、頁の {@code preventDefault}、所有者による暗黙の値の転送。
 */
class DocumentActionsTest {

    private static final String PAGE = "<html><body style='margin:0'>"
            + "<div id='panel' onclick='panel_click' style='width:200px;height:100px'>"
            + "<button id='buy' onclick='buy:sword' style='display:block;width:80px;height:30px'>Buy</button>"
            + "<button id='fwd' data-forward='click' data-forward-action='server_buy' style='display:block;width:80px;height:30px'>F</button>"
            + "<div id='silent' style='width:80px;height:20px' data-sound='ui.click'></div>"
            + "</div>"
            + "<input id='name' value='a' onfocus='focused' style='width:80px;height:20px'>"
            + "</body></html>";

    /** 受け皿に届いた順の記録。 */
    private static final class Recorder implements DocumentActions.Sink {
        final List<String> calls = new ArrayList<>();

        @Override public void inlineAction(Element holder, String eventName, String action, String payload, int button) {
            calls.add("inline " + holder.getId() + " " + eventName + " " + action + " " + payload + " b" + button);
        }

        @Override public void forward(Element holder, String eventName, String action, String payload) {
            calls.add("forward " + holder.getId() + " " + eventName + " " + action + " " + payload);
        }

        @Override public void pressed(Element element) {
            calls.add("pressed " + element.getId());
        }

        List<String> starting(String prefix) {
            return calls.stream().filter(c -> c.startsWith(prefix)).toList();
        }
    }

    private static View open(String html, Recorder sink, Ownership owner) {
        View v = BulixEngine.html(html).size(300, 200).manualTime().build();
        v.frame(0, true);
        DocumentActions.attach(v.window().getDocument(), sink, () -> owner);
        return v;
    }

    private static void click(View v, double x, double y) {
        v.input().dispatch(HostInput.pointerMove(x, y));
        v.input().dispatch(HostInput.pointerButton(MouseButton.LEFT, true));
        v.input().dispatch(HostInput.pointerButton(MouseButton.LEFT, false));
        v.frame(16, true);
    }

    @Test
    void clicksDeliverInlineActionsFromTheTargetOutward() {
        Recorder sink = new Recorder();
        try (View v = open(PAGE, sink, Ownership.CLIENT)) {
            click(v, 10, 10);
            assertEquals(List.of("inline buy onclick buy:sword buy|10.0,10.0 b0", "inline panel onclick panel_click buy|10.0,10.0 b0"),
                    sink.starting("inline"), "的から根へ、動作名を持つ要素ごとに 1 回（送る値は的の id と位置）");
            assertEquals(List.of("pressed buy"), sink.starting("pressed"), "押した部品を 1 回だけ知らせる");
        }
    }

    @Test
    void aPageThatCancelsTheEventKeepsTheActionInTheDocument() {
        Recorder sink = new Recorder();
        try (View v = open(PAGE, sink, Ownership.CLIENT)) {
            Document doc = v.window().getDocument();
            doc.getElementById("buy").addEventListener("click", e -> e.preventDefault(), false);
            click(v, 10, 10);
            assertTrue(sink.starting("inline").isEmpty(), "取り消したイベントは動作名を渡さない: " + sink.calls);
        }
    }

    @Test
    void forwardDeclarationsReachTheSinkWithTheirAction() {
        Recorder sink = new Recorder();
        try (View v = open(PAGE, sink, Ownership.CLIENT)) {
            click(v, 10, 40);
            assertEquals(List.of("forward fwd onclick server_buy fwd|10.0,40.0"), sink.starting("forward"));
            assertEquals(List.of("inline panel onclick panel_click fwd|10.0,40.0 b0"), sink.starting("inline"));
        }
    }

    @Test
    void elementsWithASoundArePressedEvenWithoutAnAction() {
        Recorder sink = new Recorder();
        try (View v = open(PAGE, sink, Ownership.CLIENT)) {
            click(v, 10, 70);
            assertEquals(List.of("pressed silent"), sink.starting("pressed"));
        }
    }

    @Test
    void serverOwnedValueControlsForwardTheirValueImplicitly() {
        Recorder client = new Recorder();
        try (View v = open(PAGE, client, Ownership.CLIENT)) {
            Element name = v.window().getDocument().getElementById("name");
            name.dispatchEvent(v.window().newEvent("change", new io.github.bulixengine.web.EventInit().setBubbles(true)));
            assertTrue(client.starting("forward").isEmpty(), "クライアント所有の欄は暗黙に送らない");
        }
        Recorder server = new Recorder();
        try (View v = open(PAGE, server, Ownership.SERVER)) {
            Element name = v.window().getDocument().getElementById("name");
            name.dispatchEvent(v.window().newEvent("change", new io.github.bulixengine.web.EventInit().setBubbles(true)));
            assertEquals(List.of("forward name onchange  a"), server.starting("forward"), "サーバー所有の欄は値を書き戻す（アクション名なし）");
        }
    }

    @Test
    void nonBubblingEventsReachThePageBeforeTheAction() {
        Recorder sink = new Recorder();
        try (View v = open(PAGE, sink, Ownership.CLIENT)) {
            Element name = v.window().getDocument().getElementById("name");
            AtomicReference<Integer> seenBefore = new AtomicReference<>();
            name.addEventListener("focus", e -> seenBefore.set(sink.calls.size()), false);
            ((HTMLElement) name).focus();
            v.frame(16, true);
            assertEquals(0, seenBefore.get(), "頁の的のリスナーが先");
            assertEquals(List.of("inline name onfocus focused  b0"), sink.starting("inline"));
        }
    }
}
