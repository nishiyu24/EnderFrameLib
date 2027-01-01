package com.nishiyu.enderframelib.devtools.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 制御棒で置いた物の、保存と読み直し。 */
class SavedDisplaysTest {

    @Test
    @DisplayName("制御棒で設定したサイトのセッション ID を往復できる（再起動後の読み直しの鍵）")
    void testSiteSessionIdRoundTrip() {
        ResourceLocation site = ResourceLocation.fromNamespaceAndPath("testmod", "pages/screen_ui");

        String itemSession = SiteSessions.itemSession(site);
        assertTrue(UiIds.isValid(itemSession), itemSession);
        SiteSessions.Parsed item = SiteSessions.parse(itemSession);
        assertNotNull(item);
        assertEquals("item", item.key());
        assertEquals(site, item.site());

        SiteSessions.Parsed floating = SiteSessions.parse(SiteSessions.floatingSession("float_0123456789", site));
        assertNotNull(floating);
        assertEquals("float_0123456789", floating.key());
        assertEquals(site, floating.site());

        assertNull(SiteSessions.parse("efsite:item"));
        assertNull(SiteSessions.parse("efsite::testmod:x"));
        assertNull(SiteSessions.parse("screen_overworld_0_0_0"));
    }

    /** アイテムはだれの手にも渡り、持っている人のクライアントが ID で頼む（EF1-15）。 */
    @Test
    @DisplayName("空アイテムに映すサイトのページは、公開にする")
    void thePageOfABlankItemIsPublic() {
        ResourceLocation site = ResourceLocation.parse("enderframelib_devtools:enderframe_ui/panel.html"); // JAR にあるページならどれでもよい
        try {
            assertTrue(((UIStateImpl) SiteSessions.ensureLoaded(SiteSessions.itemSession(site))).isPublic());
        } finally {
            EnderFrameServerState.clearAll();
        }
    }

    @Test
    @DisplayName("フローティング画面の設定を NBT に保存して復元できる")
    void testFloatingScreenNbtPersistence() {
        FloatingScreens.Entry entry = new FloatingScreens.Entry("float_abc", ResourceLocation.parse("minecraft:overworld"),
                ResourceLocation.fromNamespaceAndPath("testmod", "screen_ui"), 1.5, 64.25, -3.0, 2.4f, 1.8f, 90f, false);
        CompoundTag tag = entry.save();
        assertEquals(entry, FloatingScreens.Entry.load(tag));
        assertEquals(Math.round(2.4f * FloatingScreens.PIXELS_PER_BLOCK), entry.pixelWidth());

        // 他の仕組みのホログラム ID や壊れた記録は読まない
        CompoundTag foreign = tag.copy();
        foreign.putString("Id", "test_holo");
        assertNull(FloatingScreens.Entry.load(foreign));
        CompoundTag broken = tag.copy();
        broken.putString("Site", "Not A Valid Id");
        assertNull(FloatingScreens.Entry.load(broken));
    }
}
