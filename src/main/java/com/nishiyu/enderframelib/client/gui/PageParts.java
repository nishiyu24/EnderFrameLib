package com.nishiyu.enderframelib.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** 画面に置いた頁の部品を探し、Minecraft の画面が部品へ知らせない入力を届ける（EF8-7）。 */
public final class PageParts {
    private PageParts() {}

    /** 受け手を登録する（クライアントの初期化が 1 回呼ぶ）。 */
    public static void register(IEventBus bus) {
        bus.addListener(PageParts::escape);
        // 左のほかのボタンと、ほかの部品へフォーカスが移った後の解放は、部品へ届かない（押したままになる）
        bus.addListener((ScreenEvent.MouseButtonReleased.Post e) -> {
            for (EnderPageWidget part : on(e.getScreen())) part.part().mouseReleased(e.getMouseX(), e.getMouseY(), e.getButton());
        });
    }

    /** Minecraft の画面は、部品に聞く前に Esc で閉じる。頁が欄の編集や選択肢の一覧を閉じるのに使うなら、画面は閉じない。 */
    private static void escape(ScreenEvent.KeyPressed.Pre event) {
        if (event.getKeyCode() != InputConstants.KEY_ESCAPE) return;
        EnderPageWidget part = focused(event.getScreen());
        if (part != null && part.support().keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0)) event.setCanceled(true);
    }

    /** {@code screen} に出ている頁の部品。 */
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

    /** キーを受けている頁の部品（無ければ null）。 */
    public static @Nullable EnderPageWidget focused(@Nullable Screen screen) {
        GuiEventListener at = screen;
        while (at instanceof ContainerEventHandler box) at = box.getFocused();
        return at instanceof EnderPageWidget part && part.isActive() ? part : null;
    }

    /** この位置（GUI の単位）にある頁の部品（無ければ null）。 */
    public static @Nullable EnderPageWidget at(@Nullable Screen screen, double x, double y) {
        for (EnderPageWidget part : on(screen)) if (part.isMouseOver(x, y)) return part;
        return null;
    }
}
