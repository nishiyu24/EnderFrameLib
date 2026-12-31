package com.nishiyu.enderframelib.devtools.display;

import static com.nishiyu.enderframelib.devtools.display.DisplayRodMenu.tabButton;
import static com.nishiyu.enderframelib.devtools.display.DisplayRodMenu.text;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 制御棒のメニューの「自分」: 選んだサイトを、使ったプレイヤー自身に出す。出し方は 2 つ。
 *
 * <ul>
 *   <li>画面: カーソルで操作できる画面として開く（Esc で閉じる）。ドラッグ＆ドロップの試験用サイトなど、操作するページはこちら。</li>
 *   <li>HUD: 操作しない重ね表示として出し続ける（{@link EnderFrameAPI#hud}。「HUD を消す」まで残る）。</li>
 * </ul>
 */
final class SelfDisplay {

    /** 自分の画面・HUD の大きさ（CSS px。窓の大きさへ合わせて縮める）。 */
    static final int WIDTH = 1280;
    static final int HEIGHT = 720;

    private static final String NOT_LOADED = "notice.not_loaded";

    private SelfDisplay() {}

    /** 自分の画面として開く（呼ぶ前にメニューを閉じる）。失敗なら知らせの鍵。 */
    static @Nullable String openScreen(ServerPlayer player, ResourceLocation site) {
        return EnderFrameAPI.get().open(player, Ui.datapack(site.toString()).size(WIDTH, HEIGHT)) == null ? NOT_LOADED : null;
    }

    /** 自分の HUD に出す。失敗なら知らせの鍵。 */
    static @Nullable String showHud(ServerPlayer player, ResourceLocation site) {
        return EnderFrameAPI.get().hud(player, Ui.datapack(site.toString()).size(WIDTH, HEIGHT)) == null ? NOT_LOADED : null;
    }

    static void clearHud(ServerPlayer player) {
        EnderFrameAPI.get().clearHud(player);
    }

    /** 「自分」の欄（出し方の選択と HUD を消すボタン）。 */
    static void render(StringBuilder b, boolean hud) {
        b.append("<div class=\"row\"><span class=\"label\">").append(text("self.as")).append("</span>");
        tabButton(b, "self-screen", "self:screen", text("self.screen"), !hud);
        tabButton(b, "self-hud", "self:hud", text("self.hud"), hud);
        b.append("<button id=\"clear\" class=\"danger\" onclick=\"server:clear\">").append(text("self.clear")).append("</button></div>");
        b.append("<div class=\"label\">").append(text(hud ? "self.hud.hint" : "self.screen.hint")).append("</div>");
    }
}
