package com.nishiyu.enderframelib.server.display;

import static com.nishiyu.enderframelib.server.display.DisplayRodMenu.esc;
import static com.nishiyu.enderframelib.server.display.DisplayRodMenu.t;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.server.EnderFrameCommands;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * 制御棒のメニューの「自分」: 選んだサイトを、使ったプレイヤー自身に出す。出し方は 2 つ。
 *
 * <ul>
 *   <li>画面: カーソルで操作できる画面として開く（Esc で閉じる）。ドラッグ＆ドロップの試験用サイトなど、操作する頁はこちら。</li>
 *   <li>HUD: 操作しない重ね表示として出し続ける（{@link EnderFrameAPI#hud}。「HUD を消す」まで残る）。</li>
 * </ul>
 */
@ApiStatus.Internal
final class SelfDisplay {

    /** 自分の画面・HUD の大きさ（CSS px。窓の大きさへ合わせて縮める）。 */
    static final int WIDTH = 1280;
    static final int HEIGHT = 720;

    private SelfDisplay() {}

    /** 自分の画面として開く（呼ぶ前にメニューを閉じる）。 */
    static @Nullable String openScreen(ServerPlayer player, ResourceLocation site) {
        EnderFrameAPI.get().open(player, Ui.datapack(site.toString()).size(WIDTH, HEIGHT));
        return null;
    }

    /** 自分の HUD に出す。失敗ならメッセージ。 */
    static @Nullable String showHud(ServerPlayer player, ResourceLocation site) {
        String html = EnderFrameCommands.resolveServerHtml(site);
        if (html == null) return t(player, "サイトを読み込めませんでした。", "Could not load the site.");
        EnderFrameAPI.get().hud(player, Ui.html(html).size(WIDTH, HEIGHT));
        return null;
    }

    static void clearHud(ServerPlayer player) {
        EnderFrameAPI.get().clearHud(player);
    }

    /** 「自分」の欄（出し方の選択と HUD を消すボタン）。 */
    static void render(StringBuilder b, ServerPlayer player, boolean hud) {
        b.append("<div class=\"row\"><span class=\"label\">").append(esc(t(player, "出し方:", "Show as:"))).append("</span>");
        option(b, "self-screen", "self:screen", t(player, "画面で開く（操作できる）", "Screen (interactive)"), !hud);
        option(b, "self-hud", "self:hud", t(player, "HUD に出す", "HUD overlay"), hud);
        b.append("<button id=\"clear\" class=\"danger\" onclick=\"server:clear\">")
                .append(esc(t(player, "HUD を消す", "Clear HUD"))).append("</button></div>");
        b.append("<div class=\"label\">").append(esc(hud
                ? t(player, "サイトを選ぶと、自分の HUD に出し続けます（操作はできません）", "Pick a site to keep it on your HUD (not interactive)")
                : t(player, "サイトを選ぶと、自分の画面として開きます（Esc で閉じる）", "Pick a site to open it as your own screen (Esc closes it)")))
                .append("</div>");
    }

    private static void option(StringBuilder b, String id, String action, String label, boolean on) {
        b.append("<button id=\"").append(id).append("\"").append(on ? " class=\"on\"" : "")
                .append(" onclick=\"server:").append(action).append("\">").append(esc(label)).append("</button>");
    }
}
