package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.commands.CommandSourceStack;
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
                "state", "publish", "open", "open_inline", "debug"}) {
            assertHasChild(enderframe, name);
            assertHasChild(ef, name);
        }

        assertNull(enderframe.getChild("patch"), "ページの書き換えは無くした（値は UIState で渡す。EF8-2）");
        for (String tool : new String[]{"dev", "devkit", "desktop"}) assertNull(ef.getChild(tool), "開発用のコマンドは DevTools が足す（EF13-11）: " + tool);
        assertNull(ef.getChild("screen").getChild("place"), "本体は、置くブロックを持たない（EF13-11）");
        assertNull(ef.getChild("item").getChild("give"), "本体は、渡すアイテムを持たない（EF13-11）");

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
            for (String sub : new String[]{"load", "draw", "template", "info", "clear"}) {
                assertHasChild(node, sub);
            }
        }

        CommandNode<CommandSourceStack> item = enderframe.getChild("item");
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
}
