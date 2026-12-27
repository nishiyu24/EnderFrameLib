package com.nishiyu.enderframelib.server;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R3: サーバーは、自分が送出した DOM が宣言したアクション名だけを受け付ける。
 * {@code data-forward-action} も、従来の {@code onclick="server:…"} と同じ検証の対象になる。
 */
public class WebSessionForwardDeclarationTest {

    @Test
    void actionsDeclaredByForwardAttributesAndServerSugarAreAccepted() {
        WebSession session = new WebSession("forward-declaration", ignored -> {});
        session.loadHtml("<body>"
                + "<button id=\"buy\" data-forward=\"click\" data-forward-action=\"buy:sword\">buy</button>"
                + "<button id=\"sell\" onclick=\"server:sell\">sell</button>"
                + "<button id=\"local\" onclick=\"close\">close</button>"
                + "</body>");

        assertTrue(session.declaresAction("buy"));
        assertTrue(session.declaresAction("buy:sword"), "name:arg は name 部分だけを見る");
        assertTrue(session.declaresAction("sell"));
        assertFalse(session.declaresAction("close"), "server: の付かないアクションは送出アクションではない");
        assertFalse(session.declaresAction("drop_database"), "送出 DOM に無い名前は拒否する");
    }

    /** 文書へ直に足して送り直したボタンと欄も受け付け、消したものは断る（EF2-14）。 */
    @Test
    void elementsAddedToTheDocumentAreAccepted() {
        WebSession session = new WebSession("added-later", ignored -> {});
        session.loadHtml("<body><div id='list'></div><button id='old' onclick='server:old'>old</button></body>");
        assertTrue(session.declaresAction("old"));

        var doc = session.getDocument();
        var button = doc.createElement("button");
        button.setAttribute("onclick", "server:buy");
        doc.getElementById("list").appendChild(button);
        var field = doc.createElement("input");
        field.setId("amount");
        doc.getElementById("list").appendChild(field);
        doc.getElementById("old").remove();
        session.requestReRender();

        assertTrue(session.declaresAction("buy"), "足したボタン");
        assertTrue(session.allowsValueWrite("amount"), "足した欄");
        assertFalse(session.declaresAction("old"), "消したボタン");
    }

    @Test
    void actionsGivenByAPatchAreAccepted() {
        WebSession session = new WebSession("patched-later", ignored -> {});
        session.loadHtml("<body><button id='go'>go</button><p id='text'><button onclick='server:inner'>x</button></p></body>");
        assertFalse(session.declaresAction("start"));
        session.patchAttribute("go", "onclick", "server:start", false);
        assertTrue(session.declaresAction("start"));
        session.patchAttribute("go", "onclick", null, true);
        assertFalse(session.declaresAction("start"), "外した動作");
        assertTrue(session.declaresAction("inner"));
        session.patchText("text", "sold out");
        assertFalse(session.declaresAction("inner"), "文字に替えて消えたボタン");
    }
}
