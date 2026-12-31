package com.nishiyu.enderframelib.devtools.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.gui.InvisibleInputScreen;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** AI のツールが、ゲームでしないこと（EF13-14）。 */
class GameRulesTest {
    @Test
    @DisplayName("ワールドの削除・ほかのサーバー・アカウント・終了の確かめの画面は、操作しない")
    void someScreensStayWithTheUser() {
        String screens = "net.minecraft.client.gui.screens.";
        for (String type : List.of(screens + "worldselection.SelectWorldScreen", screens + "worldselection.EditWorldScreen", screens + "worldselection.CreateWorldScreen", screens + "multiplayer.JoinMultiplayerScreen",
                screens + "DirectJoinServerScreen", screens + "ConnectScreen", screens + "ShareToLanScreen", screens + "ConfirmScreen", "com.mojang.realmsclient.gui.screens.RealmsCreateRealmScreen",
                screens + "MultiplayerOptionsScreen", screens + "WorldOptionsScreen", screens + "social.SocialInteractionsScreen", screens + "friends.FriendsOverlayScreen", screens + "reporting.ChatReportScreen",
                "com.mojang.realmsclient.RealmsMainScreen", "some.mod.AccountSwitcherScreen", "some.mod.MicrosoftLoginScreen")) assertTrue(GameScreen.closed(type), type);
        for (String type : List.of(screens + "TitleScreen", screens + "PauseScreen", screens + "ChatScreen", screens + "options.OptionsScreen", screens + "inventory.InventoryScreen", screens + "inventory.CraftingScreen",
                "some.mod.MachineScreen")) assertFalse(GameScreen.closed(type), type);
    }

    @Test
    @DisplayName("ボタンの文は、大文字と小文字、点の書き方が違っても同じと見る")
    void namesAreForgiving() {
        assertEquals(GameScreen.plain("Options..."), GameScreen.plain(" options… "));
        assertNotEquals(GameScreen.plain("Options"), GameScreen.plain("Options..."));
    }

    /** 26 の {@code Button} と同じ形。 */
    private abstract static class Knob extends AbstractWidget {
        Knob() { super(0, 0, 10, 10, Component.empty()); }

        private abstract static class Plain extends Knob {}
    }

    @Test
    @DisplayName("部品の種類は、どの版でも同じ名前で答える（26 のボタンの型は Button.Plain。EF13-15）")
    void kindsAreTheSameInEveryVersion() {
        assertEquals("button", GameScreen.kind(Button.class));
        assertEquals("knob", GameScreen.kind(Knob.Plain.class));
        assertEquals("knob", GameScreen.kind(Knob.class), "部品でない型の中の部品は、そのまま");
    }

    @Test
    @DisplayName("ワールドの中のページの欄に打つ画面も、ページの画面と見る（どのページかを答え、Ctrl 付きのキーを通す）")
    void typingIntoThePageOfAWorldIsAPageToo() {
        assertEquals("block:minecraft:overworld/1,2,3", GameScreen.page(new InvisibleInputScreen("block:minecraft:overworld/1,2,3", null)));
        assertNull(GameScreen.page(null));
    }

    @Test
    @DisplayName("Minecraft の中の口は、引数の型まで決めて呼ぶ（同じ名前で数の同じ口が、版によって増える）")
    void theInsideIsCalledByItsTypes() {
        for (var method : Inside.class.getDeclaredMethods()) {
            if (method.getName().equals("call")) assertTrue(List.of(method.getParameterTypes()).contains(Class[].class), method.toString());
        }
    }

    @Test
    @DisplayName("ワールドを LAN に公開するコマンドは、書き方を変えても断る")
    void neverPublishesTheWorld() {
        for (String line : List.of("/publish", " /publish true", "/ publish", "/minecraft:publish", "/execute as @s run publish", "/execute run execute run minecraft:publish true")) assertTrue(GameHands.publishes(line), line);
        for (String line : List.of("/say publish", "/give @s stone", "publish", "/publisher", "/tellraw @a \"run\"", "")) assertFalse(GameHands.publishes(line), line);
    }
}
