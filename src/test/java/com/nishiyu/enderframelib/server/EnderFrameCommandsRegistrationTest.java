package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.nishiyu.enderframelib.server.display.FloatingScreens;
import com.nishiyu.enderframelib.server.display.SiteSessions;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class EnderFrameCommandsRegistrationTest {

    @BeforeEach
    void setUp() {
        EnderFrameServerState.clearAll();
    }

    @AfterEach
    void tearDown() {
        EnderFrameServerState.clearAll();
    }

    @Test
    @DisplayName("enderframe および ef コマンドが全サブコマンド構造を含めて正しく登録される")
    void testCommandRegistrationStructure() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        EnderFrameCommands.register(dispatcher);

        LiteralCommandNode<CommandSourceStack> enderframe = dispatcher.getRoot().getChild("enderframe") instanceof LiteralCommandNode<CommandSourceStack> node ? node : null;
        assertNotNull(enderframe, "enderframe コマンドがルートに登録されている必要があります");

        LiteralCommandNode<CommandSourceStack> ef = dispatcher.getRoot().getChild("ef") instanceof LiteralCommandNode<CommandSourceStack> node ? node : null;
        assertNotNull(ef, "短縮形 ef コマンドがルートに登録されている必要があります");

        // enderframe の主要カテゴリチェック
        for (String name : new String[]{"hud", "hologram", "block", "screen", "item", "session",
                "state", "publish", "dev", "devkit", "open", "open_inline", "desktop", "debug"}) {
            assertHasChild(enderframe, name);
            assertHasChild(ef, name);
        }

        assertNull(enderframe.getChild("patch"), "頁の書き換えは無くした（値は UIState で渡す。EF8-2）");

        assertHasChild(enderframe.getChild("debug"), "server");

        CommandNode<CommandSourceStack> hud = enderframe.getChild("hud");
        assertHasChild(hud, "set");
        assertHasChild(hud, "clear");

        CommandNode<CommandSourceStack> hologram = enderframe.getChild("hologram");
        assertHasChild(hologram, "spawn");
        assertHasChild(hologram, "bind");
        assertHasChild(hologram, "remove");
        assertHasChild(hologram, "clear");
        assertHasChild(hologram, "list");

        // block は screen と同じ構造
        for (String name : new String[]{"screen", "block"}) {
            CommandNode<CommandSourceStack> node = enderframe.getChild(name);
            for (String sub : new String[]{"place", "load", "draw", "template", "info", "clear"}) {
                assertHasChild(node, sub);
            }
        }

        CommandNode<CommandSourceStack> item = enderframe.getChild("item");
        assertHasChild(item, "give");
        assertHasChild(item, "bind");

        CommandNode<CommandSourceStack> session = enderframe.getChild("session");
        assertHasChild(session, "load");
        assertHasChild(session, "clear");
        assertHasChild(session, "clear_all");
        assertHasChild(session, "list");
        assertHasChild(session, "info");
    }

    private void assertHasChild(CommandNode<CommandSourceStack> parent, String childName) {
        assertNotNull(parent.getChild(childName), "ノード '" + parent.getName() + "' に子ノード '" + childName + "' が存在する必要があります");
    }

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
