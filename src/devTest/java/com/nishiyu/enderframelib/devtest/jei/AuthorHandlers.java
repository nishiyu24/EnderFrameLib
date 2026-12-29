package com.nishiyu.enderframelib.devtest.jei;

import com.nishiyu.enderframelib.devtest.container.SampleContainerScreen;
import io.github.bulixengine.web.DOMRect;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IClickableIngredient;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** MOD の作者が、自分の画面（{@link SampleContainerScreen}）のために JEI へ登録したもの（{@link DevTestJeiPlugin#author} の間だけ答える）。 */
final class AuthorHandlers {
    private AuthorHandlers() {}

    static void register(IGuiHandlerRegistration registration) {
        registration.addGuiContainerHandler(SampleContainerScreen.class, new Items16());
        registration.addGhostIngredientHandler(SampleContainerScreen.class, new Ghosts());
    }

    private static Rect2i box(SampleContainerScreen gui, String id) {
        DOMRect r = gui.elementBounds(id);
        return r == null ? new Rect2i(0, 0, 0, 0) : gui.toScreenRect((int) r.getX(), (int) r.getY(), (int) r.getWidth(), (int) r.getHeight());
    }

    private static final class Items16 implements IGuiContainerHandler<SampleContainerScreen> {
        @Override
        public Optional<IClickableIngredient<?>> getClickableIngredientUnderMouse(IClickableIngredientFactory factory, SampleContainerScreen gui, double x, double y) {
            Rect2i at = box(gui, "lookup");
            if (!DevTestJeiPlugin.author || !at.contains((int) x, (int) y)) return Optional.empty();
            return factory.createBuilder(new ItemStack(Items.EMERALD)).buildWithArea(at).map(c -> c);
        }
    }

    private static final class Ghosts implements IGhostIngredientHandler<SampleContainerScreen> {
        @Override
        public <I> List<Target<I>> getTargetsTyped(SampleContainerScreen gui, ITypedIngredient<I> ingredient, boolean doStart) {
            if (!DevTestJeiPlugin.author) return List.of();
            Rect2i at = box(gui, "filter-2");
            return List.of(new Target<>() {
                @Override public Rect2i getArea() { return at; }
                @Override public void accept(I got) { DevTestJeiPlugin.dropped = got; }
            });
        }

        @Override public void onComplete() {}
    }
}
