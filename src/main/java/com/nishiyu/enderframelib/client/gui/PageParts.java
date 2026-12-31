package com.nishiyu.enderframelib.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.KeyPress;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** 画面に置いたページの部品を探し、Minecraft の画面が部品へ知らせない入力を届ける（EF8-7）。 */
public final class PageParts {
    private PageParts() {}

    /** 受け手を登録する（クライアントの初期化が 1 回呼ぶ）。 */
    public static void register(ClientEvents events) {
        events.screenKey(PageParts::escape);
        // 左のほかのボタンと、ほかの部品へフォーカスが移った後の解放は、部品へ届かない（押したままになる）
        events.screenReleased((screen, x, y, button) -> {
            for (EnderPageWidget part : on(screen)) part.part().mouseReleased(x, y, button);
        });
    }

    /** Minecraft の画面は、部品に聞く前に Esc で閉じる。ページが欄の編集や選択肢の一覧を閉じるのに使うなら、画面は閉じない。 */
    private static boolean escape(KeyPress press) {
        if (!press.is(InputConstants.KEY_ESCAPE)) return false;
        EnderPageWidget part = focused(press.screen());
        return part != null && part.support().keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
    }

    /** {@code screen} に出ているページの部品。 */
    public static List<EnderPageWidget> on(@Nullable Screen screen) {
        List<EnderPageWidget> found = new ArrayList<>();
        if (screen != null) collect(screen, found);
        return found;
    }

    private static void collect(ContainerEventHandler box, List<EnderPageWidget> found) {
        for (GuiEventListener child : box.children()) {
            if (child instanceof EnderPageWidget part) {
                if (part.visible) found.add(part);
            } else if (child instanceof ContainerEventHandler inner) {
                collect(inner, found);
            }
        }
    }

    /** キーを受けているページの部品（無ければ null）。 */
    public static @Nullable EnderPageWidget focused(@Nullable Screen screen) {
        GuiEventListener at = screen;
        while (at instanceof ContainerEventHandler box) at = box.getFocused();
        return at instanceof EnderPageWidget part && part.isActive() ? part : null;
    }

    /** この位置（GUI の単位）にあるページの部品（無ければ null）。 */
    public static @Nullable EnderPageWidget at(@Nullable Screen screen, double x, double y) {
        for (EnderPageWidget part : on(screen)) if (part.isMouseOver(x, y)) return part;
        return null;
    }
}
