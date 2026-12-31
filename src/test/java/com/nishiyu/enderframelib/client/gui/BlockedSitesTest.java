package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.LanguageFiles;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.media.Refusal;
import com.nishiyu.enderframelib.client.media.RefusalReason;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import io.github.bulixengine.web.HTMLElement;
import io.github.bulixengine.web.HTMLInputElement;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 設定の画面で、ページが使おうとして止めたサイトを、1 つずつ許す（EF5-3）。 */
class BlockedSitesTest {
    private static final String MOD = "blocked_sites_test";

    @TempDir Path dir;
    private final EnderFrameBuiltInConfig config = new EnderFrameBuiltInConfig();
    private Supplier<Path> savedDir;
    private Runnable language;
    private EnderConfigScreen screen;
    private SessionContext session;

    @BeforeEach
    void register() {
        language = LanguageFiles.use("ja_jp");
        savedDir = EnderConfigManager.configDirProvider;
        EnderConfigManager.configDirProvider = () -> dir;
        EnderConfigManager.register(MOD, EnderFrameBuiltInConfig.class, config);
    }

    @AfterEach
    void close() {
        if (screen != null) ClientWebManager.clearSession(screen.getWebSessionId());
        EnderConfigManager.configDirProvider = savedDir;
        language.run();
    }

    private void open(Refusal... refused) {
        screen = new EnderConfigScreen(null, MOD, new BlockedSites(List.of(refused)));
        screen.support().load(false);
        session = ClientWebManager.getSession(screen.getWebSessionId());
        SessionTesting.step(session, 1000);
    }

    private String say(String id) { return SessionTesting.read(session, () -> session.element(id).getTextContent()); }

    private void press(String selector) {
        try {
            var button = (HTMLElement) SessionTesting.read(session, () -> session.dom().querySelector(selector));
            session.post(button::click);
            SessionTesting.step(session);
            SessionTesting.step(session);
        } catch (NullPointerException ignored) {
            // 親の画面を出すところは Minecraft のエンティティが要る（試験には無い）
        }
    }

    private void allow(String site) { press("[onclick='allow_media:" + site + "']"); }

    @Test
    @DisplayName("押したサイトだけを許す。保存するまでは、何も許さない")
    void onlyTheChosenSiteIsAllowed() {
        open(new Refusal(RefusalReason.SITE, "example.com"), new Refusal(RefusalReason.SITE, "cdn.test"));
        allow("example.com");
        assertEquals("example.com", ((HTMLInputElement) SessionTesting.read(session, () -> session.element("field_allowedMediaDomains"))).getValue());
        assertEquals("保存すると許可", say("allow_example.com"));
        assertEquals("許可", say("allow_cdn.test"));
        assertFalse(config.enableExternalWebMedia);
        assertEquals("", config.allowedMediaDomains);

        allow("cdn.test");
        press("[onclick='save_config']");
        assertTrue(config.enableExternalWebMedia);
        assertEquals("example.com, cdn.test", config.allowedMediaDomains);
        assertFalse(config.allowYtDlp, "外部のプログラムまでは許さない");
    }

    @Test
    @DisplayName("YouTube は、要るサイトと yt-dlp をまとめて許す")
    void youTubeIsAllowedAsAWhole() {
        config.allowedMediaDomains = "example.com, *.googlevideo.com";
        open(new Refusal(RefusalReason.YOUTUBE, Refusal.YOUTUBE_SITE));
        allow("youtube.com");
        press("[onclick='save_config']");
        assertTrue(config.enableExternalWebMedia && config.allowYtDlp);
        assertEquals("example.com, *.googlevideo.com, youtube.com, youtu.be", config.allowedMediaDomains, "もう許しているサイトは足さない");
    }

    @Test
    @DisplayName("どのサイトも許している人の設定を、1 つのサイトに狭めない")
    void allowingEverySiteStaysSo() {
        config.enableExternalWebMedia = true;
        open(new Refusal(RefusalReason.YOUTUBE, Refusal.YOUTUBE_SITE));
        allow("youtube.com");
        press("[onclick='save_config']");
        assertTrue(config.allowYtDlp);
        assertEquals("", config.allowedMediaDomains);
    }

    @Test
    @DisplayName("止めたものが無ければ、何も並べない")
    void nothingIsListedWhenNothingWasBlocked() {
        open();
        assertNull(SessionTesting.read(session, () -> session.element("blocked_media")));
    }
}
