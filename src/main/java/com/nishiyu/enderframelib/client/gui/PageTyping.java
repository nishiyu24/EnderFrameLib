package com.nishiyu.enderframelib.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.PageTool;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.KeyPress;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import org.jetbrains.annotations.Nullable;

/**
 * ページの欄に打つ間のキーを、ほかの MOD の受け手より先にページへ渡す（EF7-5）。レシピを見る MOD は Minecraft の欄しか欄と見ないので、アイテムの上に
 * ポインターがあると、ページの欄に打った「r」でレシピを開く。ページの外を押したらページの欄から離れ、ページを押したら画面のほかの部品から離れる
 * （打つ先は、いつも最後に押した所）。
 */
public final class PageTyping {
    private PageTyping() {}

    /** 受け手を登録する（クライアントの初期化が 1 回呼ぶ）。キーは {@code KeyboardHandlerMixin} が渡す。 */
    public static void register(ClientEvents events) { events.screenPressedFirst(PageTyping::pressed); }

    /** ページに重ねたツールのキーか、欄に打っているキーなら、渡して true（ほかの受け手には見せない）。 */
    public static boolean take(KeyPress press) {
        if (PageTool.get().key(press)) return true;
        Screen screen = press.screen();
        EnderScreen page = typed(screen);
        if (page == null || page != screen && press.is(InputConstants.KEY_ESCAPE)) return false; // 部品のページの Esc は PageParts が受ける
        GuiEventListener other = page == screen ? screen.getFocused() : null; // ほかの MOD が画面に足した部品（EMI の検索の欄など）
        if (other != null && other.isFocused()) return false;
        screen.afterKeyboardAction();
        press.toScreen();
        return true;
    }

    /** ページの欄に打っているか。 */
    public static boolean typing(@Nullable Screen screen) { return screen != null && typed(screen) != null; }

    static void pressed(Screen screen, double x, double y, int button) {
        boolean inside = ViewerAnswers.areas(screen).stream().anyMatch(area -> holds(area, x, y));
        if (inside && screen instanceof EnderScreen && screen.getFocused() != null) screen.setFocused(null);
        EnderScreen page = inside ? null : typed(screen);
        if (page != null) page.unfocusWebInput();
    }

    /** 欄に打っているページ（無ければ null）。 */
    private static @Nullable EnderScreen typed(Screen screen) {
        EnderScreen page = screen instanceof EnderScreen whole ? whole : PageParts.focused(screen);
        return page != null && page.support().editing() ? page : null;
    }

    private static boolean holds(Rect2i area, double x, double y) {
        return x >= area.getX() && y >= area.getY() && x < area.getX() + area.getWidth() && y < area.getY() + area.getHeight();
    }
}
