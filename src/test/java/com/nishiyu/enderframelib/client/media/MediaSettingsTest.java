package com.nishiyu.enderframelib.client.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 利用者の設定を、外部のメディアの取得が読む所へコピーする（{@link MediaSettings#apply}）。 */
class MediaSettingsTest {
    private final EnderFrameBuiltInConfig config = new EnderFrameBuiltInConfig();

    @BeforeEach
    void defaults() { MediaSettings.apply(new EnderFrameBuiltInConfig()); }

    @AfterEach
    void restore() { MediaSettings.apply(new EnderFrameBuiltInConfig()); }

    /** 許可が変わったときだけ true を返す（出なかったページを引き直し、知らせ直す合図）。 */
    @Test
    void tellsWhetherTheAllowanceChanged() {
        assertFalse(MediaSettings.apply(config), "同じ設定");
        config.maxVideoDownloadMb = 7;
        assertFalse(MediaSettings.apply(config), "動画の大きさの上限は、許可ではない");
        assertEquals(7L * 1024 * 1024, MediaSettings.maxVideoDownloadBytes);
        config.enableExternalWebMedia = !config.enableExternalWebMedia;
        assertTrue(MediaSettings.apply(config));
        assertFalse(MediaSettings.apply(config));
        config.allowedMediaDomains = "example.com";
        assertTrue(MediaSettings.apply(config));
        config.allowYtDlp = !config.allowYtDlp;
        assertTrue(MediaSettings.apply(config));
        config.blockPrivateNetworkAccess = !config.blockPrivateNetworkAccess;
        assertTrue(MediaSettings.apply(config));
    }

    @Test
    void readsPastedAddressesAsSites() {
        config.allowedMediaDomains = " example.com, https://img.example.org/a/b.png ,, http://example.net";
        MediaSettings.apply(config);
        assertEquals(Set.of("example.com", "img.example.org", "example.net"), MediaSettings.CONFIG_ALLOWED_DOMAINS);
        config.allowedMediaDomains = " ";
        MediaSettings.apply(config);
        assertEquals(Set.of(), MediaSettings.CONFIG_ALLOWED_DOMAINS);
    }
}
