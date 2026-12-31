package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.LanguageFiles;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageSpeech;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.dom.SpokenElement;
import com.nishiyu.enderframelib.dom.SpokenElement.Role;
import io.github.bulixengine.web.HTMLElement;
import net.minecraft.client.gui.narration.ScreenNarrationCollector;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** フォーカスした要素を Minecraft のナレーターへ渡す（EF5-6）。読む文は、Minecraft の画面と同じ集め方で文字にして見る。 */
class PageNarrationTest {
    private static final String SESSION = "page_narration";

    private final PageNarration narration = new PageNarration();
    private final ScreenNarrationCollector minecraft = new ScreenNarrationCollector();
    private Runnable language;
    private SessionContext session;

    @BeforeEach
    void open() {
        language = LanguageFiles.use("ja_jp");
        session = ClientWebManager.getOrCreateSession(SESSION);
    }

    @AfterEach
    void close() {
        ClientWebManager.clearSession(SESSION);
        language.run();
    }

    private void page(String html) {
        session.post(() -> session.loadLocalHtml("<title>店</title>" + html, 300, 200));
        SessionTesting.step(session, 1000);
    }

    private void focus(String id) {
        session.post(() -> ((HTMLElement) session.element(id)).focus());
        SessionTesting.step(session);
    }

    private @Nullable PageSpeech speech() { return session.frame().speech(); }

    /** フレームを受け取り、変わっていれば読む（変わっていなければ null）。 */
    private @Nullable String heard() {
        if (!narration.changed(speech())) return null;
        minecraft.update(narration::narrate);
        return minecraft.collectNarrationText(false);
    }

    @Test
    @DisplayName("ナレーターを使わない人のページでは、読む文を作らない。使い始めると、触らなくても今のものが届く")
    void nothingIsReadFromThePageUntilAsked() {
        page("<button id=a>買う</button>");
        focus("a");
        assertNull(speech());
        session.narrate(true);
        assertNotNull(speech());
        assertEquals("店", speech().title());
        assertEquals("買う", speech().words().name());
        session.narrate(false);
        assertNull(speech());
    }

    @Test
    @DisplayName("フォーカスが移るたびに、移った先だけを読む。同じ名前の要素が並んでいても読む")
    void everyMoveIsReadOnce() {
        session.narrate(true);
        page("<div><button id=a>買う</button><button id=b>買う</button><button id=c>買う</button><p id=t>文</p></div>");
        assertEquals("", heard(), "まだ何にも乗っていない");
        for (String id : new String[] {"a", "b", "c", "a"}) {
            focus(id);
            String text = heard();
            assertTrue(text != null && text.contains("買う"), id + ": " + text);
            SessionTesting.step(session);
            assertNull(heard(), id + ": 変わらない間は読まない");
        }
        session.post(() -> ((HTMLElement) session.element("a")).blur());
        SessionTesting.step(session);
        heard();
        assertFalse(narration.narrate(null), "フォーカスが無ければ、Minecraft の部品を読む");
    }

    @Test
    @DisplayName("同じ要素のまま値が変われば、変わった文だけを読む")
    void changedValuesAreRead() {
        session.narrate(true);
        page("<label><input id=x type=checkbox> 通知</label>");
        focus("x");
        String first = heard();
        assertTrue(first.startsWith("通知のチェックボックス：") && first.endsWith("スペースキーを押して切り替えます"), first);
        session.post(() -> ((HTMLElement) session.element("x")).click());
        SessionTesting.step(session);
        String second = heard();
        assertTrue(second.startsWith("通知のチェックボックス：") && !second.contains("スペースキー"), second);
        assertFalse(first.startsWith(second), "オンとオフで違う文になる: " + second);
    }

    @Test
    @DisplayName("役割ごとの文")
    void sentences() {
        assertEquals("音量スライダー：50", say(Role.SLIDER, "音量", "50", null, null));
        assertEquals("大きさの選択肢：大", say(Role.CHOICE, "大きさ", "大", null, null));
        assertEquals("名前の編集欄", say(Role.EDIT, "名前", "", null, null));
        assertEquals("合言葉の編集欄", say(Role.EDIT, "合言葉", null, null, null), "伏せ字の欄");
        assertEquals("戻るリンク", say(Role.LINK, "戻る", null, null, null));
        assertEquals("見出し、開いています", say(Role.OTHER, "見出し", null, null, true));
        assertEquals("名前なしリンク", say(Role.LINK, "", null, null, null));
        assertEquals("ただの箱", say(Role.OTHER, "ただの箱", null, null, null));
    }

    private static String say(Role role, String name, @Nullable String value, @Nullable Boolean on, @Nullable Boolean expanded) {
        return PageNarration.sentence(new SpokenElement(role, name, value, on, expanded, "")).getString();
    }
}
