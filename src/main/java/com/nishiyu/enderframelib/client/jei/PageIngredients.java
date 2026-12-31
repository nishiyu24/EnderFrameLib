package com.nishiyu.enderframelib.client.jei;

import com.nishiyu.enderframelib.api.FluidAmount;
import com.nishiyu.enderframelib.client.gui.ViewerAnswers;
import com.nishiyu.enderframelib.loader.jei.JeiFluid;
import java.util.Collection;
import java.util.Optional;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGlobalGuiHandler;
import mezz.jei.api.runtime.IClickableIngredient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * コンテナ画面で、ポインターの下のページのアイテムと液体（{@code data-item}・{@code data-fluid}・{@code item:} の画像）を JEI に答える（R・U でレシピ）。
 * ページは、画面まるごとのものと、画面の一部に置いたもの。
 *
 * <p>どの画面にも効く口で答えるのは、JEI がこの口を、画面ごとの登録（MOD の作者のもの）の後に聞くから。JEI 19.24 より前の版には
 * この口が無く、コンテナ画面のページのアイテムからは引けない（ほかの連携は効く）。</p>
 */
final class PageIngredients implements IGlobalGuiHandler {
    /** ポインターの下のアイテムを JEI が強調する四角の一辺（GUI の座標）。 */
    static final int AREA = 16;

    @Override
    public @NotNull Optional<IClickableIngredient<?>> getClickableIngredientUnderMouse(@NotNull IClickableIngredientFactory factory, double mouseX, double mouseY) {
        return under(Minecraft.getInstance().screen, factory, mouseX, mouseY);
    }

    static Optional<IClickableIngredient<?>> under(@Nullable Screen screen, IClickableIngredientFactory factory, double mouseX, double mouseY) {
        Object found = ViewerAnswers.under(screen, mouseX, mouseY);
        int x = (int) Math.round(mouseX) - AREA / 2, y = (int) Math.round(mouseY) - AREA / 2;
        if (found instanceof ItemStack stack) return factory.createBuilder(stack).buildWithArea(x, y, AREA, AREA).map(c -> c);
        if (found instanceof FluidAmount fluid) return clickable(factory, JeiFluid.of(fluid), x, y);
        return Optional.empty();
    }

    private static <F> Optional<IClickableIngredient<?>> clickable(IClickableIngredientFactory factory, JeiFluid<F> fluid, int x, int y) {
        return factory.createBuilder(fluid.type(), fluid.fluid()).buildWithArea(x, y, AREA, AREA).map(c -> c);
    }

    /** JEI の一覧を置かない所。 */
    @Override
    public @NotNull Collection<Rect2i> getGuiExtraAreas() {
        return ViewerAnswers.areas(Minecraft.getInstance().screen);
    }
}
