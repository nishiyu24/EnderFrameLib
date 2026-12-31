package com.nishiyu.enderframelib.client.gui;

import com.mojang.blaze3d.platform.Window;
import com.nishiyu.enderframelib.api.FluidAmount;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.api.client.GhostDropTarget;
import com.nishiyu.enderframelib.api.client.ScreenSupport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** レシピを見る MOD（JEI・EMI・REI）へ、ページについて答えること。相手の型は使わない（つなぐのは {@code client.jei} など）。 */
public final class ViewerAnswers {
    private ViewerAnswers() {}

    /** ページが占める所。一覧はここを避ける（{@code aside}・{@code dialog[open]}・{@code data-jei-exclude} ほかを含む）。 */
    public static List<Rect2i> areas(@Nullable Screen screen) {
        List<Rect2i> out = new ArrayList<>();
        if (screen instanceof AbstractEnderContainerScreen<?> container) out.addAll(container.getWebExclusionZones());
        else if (screen instanceof EnderScreen whole) out.add(whole.getWebViewportBounds());
        for (EnderPageWidget part : PageParts.on(screen)) out.add(part.getWebViewportBounds());
        return out;
    }

    /** この位置（GUI の単位）のページの要素が見せている {@link ItemStack} か {@link FluidAmount}。無ければ null。 */
    public static @Nullable Object under(@Nullable Screen screen, double x, double y) {
        Object found = null;
        if (screen instanceof AbstractEnderContainerScreen<?> container) {
            found = container.getHoveredWebIngredient(x, y);
        } else {
            EnderPageWidget part = PageParts.at(screen, x, y);
            ScreenSupport page = part != null ? part.support() : screen instanceof EnderScreen whole ? whole.support() : null;
            if (page != null) found = page.ingredientAt(page.toWebX(x), page.toWebY(y));
        }
        return found instanceof ItemStack stack && !stack.isEmpty() || found instanceof FluidAmount fluid && !fluid.isEmpty() ? found : null;
    }

    /** {@link #under} の、今のポインターの位置。 */
    public static @Nullable Object underMouse(@Nullable Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        Window window = mc.getWindow();
        return under(screen, mc.mouseHandler.xpos() * window.getGuiScaledWidth() / Math.max(1, window.getScreenWidth()),
                mc.mouseHandler.ypos() * window.getGuiScaledHeight() / Math.max(1, window.getScreenHeight()));
    }

    /** 一覧のアイテムを落とせる所。 */
    public static List<GhostDropTarget> targets(@Nullable Screen screen) {
        return screen instanceof AbstractEnderContainerScreen<?> container ? container.getGhostTargets() : List.of();
    }

    /** {@code value}（{@link ItemStack} か {@link FluidAmount}）を、この位置のページの要素へ落とす。受ける要素が無ければ false。 */
    public static boolean drop(@Nullable Screen screen, @Nullable Object value, double x, double y) {
        if (!(value instanceof ItemStack) && !(value instanceof FluidAmount)) return false;
        for (GhostDropTarget target : targets(screen)) {
            if (!target.screenBounds().contains((int) x, (int) y)) continue;
            target.accept(value);
            return true;
        }
        return false;
    }
}
