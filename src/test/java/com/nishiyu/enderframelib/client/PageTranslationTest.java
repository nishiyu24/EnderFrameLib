package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.LanguageFiles;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ページの {@code {{i18n:…}}} を、ゲームの言語ファイルの文にする。 */
class PageTranslationTest {
    private static final String SESSION = "page_translation";

    @AfterEach
    void close() { ClientWebManager.clearSession(SESSION); }

    private static String shown(String text) {
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION);
        session.post(() -> session.loadLocalHtml("<p id='x'>" + text + "</p>", 300, 100));
        SessionTesting.step(session, 1000);
        return SessionTesting.read(session, () -> session.element("x").getTextContent());
    }

    @Test
    @DisplayName("値の入る文に、ページの値が入る（EF5-6）")
    void argumentsAreFilledIn() {
        assertEquals("Save button", shown("{{i18n:gui.narrate.button, 'Save'}}"), "Minecraft の文");
        Runnable back = LanguageFiles.use("en_us");
        try {
            assertEquals("1, -60, 8 and 2 more.", shown("{{i18n:enderframelib.notice.more, '1, -60, 8', '2'}}."));
            assertEquals("Datapack UI not found: a:b (place it at data/a/enderframe_ui/b.html)", shown("{{i18n:commands.enderframelib.ui.none, 'a:b', 'a', 'b'}}"));
        } finally {
            back.run();
        }
    }

    @Test
    @DisplayName("値を取らない文の % は、そのまま出る")
    void aPlainPercentSignIsText() {
        Runnable back = LanguageFiles.use("en_us");
        try {
            assertEquals("Media Volume (%)", shown("{{i18n:enderframelib.configuration.mediaVolume}}"));
        } finally {
            back.run();
        }
    }
}
