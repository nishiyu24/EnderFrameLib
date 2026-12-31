package com.nishiyu.enderframelib.client.jei;

import com.nishiyu.enderframelib.api.FluidAmount;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.api.client.GhostDropTarget;
import com.nishiyu.enderframelib.loader.jei.JeiFluid;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IScreenHelper;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * JEI の一覧のアイテムを、コンテナ画面のページへ落とす。ドロップ先はページの {@code data-ghost-slot}・{@code data-dropzone}・{@code data-ghost-item} の要素で、
 * 外形と受け取りは画面の {@code getGhostTargets} が決める。アイテムと液体だけを受ける。
 */
final class PageGhostTargets implements IGhostIngredientHandler<AbstractEnderContainerScreen<?>> {
    private @Nullable IScreenHelper screens;

    /** 動いている JEI の、画面ごとの登録を引く口（JEI が止まったら null）。 */
    void screens(@Nullable IScreenHelper helper) { screens = helper; }

    @Override
    public <I> @NotNull List<Target<I>> getTargetsTyped(@NotNull AbstractEnderContainerScreen<?> gui, @NotNull ITypedIngredient<I> ingredient, boolean doStart) {
        Object value = JeiFluid.fromJei(ingredient.getIngredient());
        if (!(value instanceof ItemStack) && !(value instanceof FluidAmount)) return List.of();
        List<GhostDropTarget> targets = gui.getGhostTargets();
        if (targets.isEmpty()) return List.of();
        List<Rect2i> taken = others(gui, ingredient);
        List<Target<I>> out = new ArrayList<>();
        for (GhostDropTarget target : targets) {
            Rect2i at = target.screenBounds();
            int x = at.getX() + at.getWidth() / 2, y = at.getY() + at.getHeight() / 2;
            if (taken.stream().noneMatch(t -> t.contains(x, y))) out.add(new PageTarget<>(target));
        }
        return out;
    }

    /** ほかの登録が同じ画面に出すドロップ先。JEI は全ての登録のドロップ先を重ねて塗り、落としたときに誰が受けるかは登録の順にもよらないので、こちらが譲る。 */
    private <I> List<Rect2i> others(AbstractEnderContainerScreen<?> gui, ITypedIngredient<I> ingredient) {
        if (screens == null) return List.of();
        List<Rect2i> out = new ArrayList<>();
        for (IGhostIngredientHandler<AbstractEnderContainerScreen<?>> other : screens.<AbstractEnderContainerScreen<?>>getGhostIngredientHandlers(gui)) {
            if (other == this) continue;
            for (Target<I> target : other.getTargetsTyped(gui, ingredient, false)) out.add(target.getArea());
        }
        return out;
    }

    @Override
    public void onComplete() {}

    /** ページのドロップ先 1 つ。 */
    private record PageTarget<I>(GhostDropTarget target) implements Target<I> {
        @Override
        public @NotNull Rect2i getArea() {
            return target.screenBounds();
        }

        @Override
        public void accept(@NotNull I ingredient) {
            target.accept(JeiFluid.fromJei(ingredient));
        }
    }
}
