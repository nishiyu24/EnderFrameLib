package com.nishiyu.enderframelib.devtest.jei;

import com.nishiyu.enderframelib.client.gui.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.client.gui.WebRecipeViewerBridge.GhostDropTarget;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * JEI のゴーストの品物を MOD のコンテナ画面の頁へ落とす（{@link DevTestJeiPlugin}）。的は頁の {@code data-ghost-slot}・{@code data-dropzone}・
 * {@code data-ghost-item} の要素で、外形と受け取りは MOD の {@code WebRecipeViewerBridge} が決める。品物と液体だけを受ける。
 */
public final class WebScreenGhostHandler implements IGhostIngredientHandler<AbstractEnderContainerScreen<?>> {

    @Override
    public <I> List<Target<I>> getTargetsTyped(AbstractEnderContainerScreen<?> gui, ITypedIngredient<I> ingredient, boolean doStart) {
        I value = ingredient.getIngredient();
        if (!(value instanceof ItemStack) && !(value instanceof FluidStack)) return List.of();
        List<Target<I>> out = new ArrayList<>();
        for (GhostDropTarget target : gui.getGhostTargets()) out.add(new WebTarget<>(target));
        return out;
    }

    @Override
    public void onComplete() {}

    /** 頁の的 1 つ。 */
    private record WebTarget<I>(GhostDropTarget target) implements Target<I> {
        @Override
        public Rect2i getArea() {
            return target.screenBounds();
        }

        @Override
        public void accept(I ingredient) {
            target.accept(ingredient);
        }
    }
}
