package com.nishiyu.enderframelib.client.emi;

import com.nishiyu.enderframelib.api.FluidAmount;
import com.nishiyu.enderframelib.api.client.GhostDropTarget;
import com.nishiyu.enderframelib.client.boot.ClientSupportImpl;
import com.nishiyu.enderframelib.client.gui.ViewerAnswers;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.EmiDragDropHandler;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.EmiStackInteraction;
import dev.emi.emi.api.widget.Bounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

/**
 * レシピビューア EMI との連携（EF7-5）。使う MOD は何も書かなくてよい: ページの範囲を一覧が避け、ページのアイテムからレシピを引け、一覧のアイテムをページへ落とせる。
 * EMI が働くのは、コンテナの画面だけ（サーバーが開いたページなどからは引けない。引くと持ち物の画面に替わり、ページへ戻れない）。
 */
@EmiEntrypoint
public final class EmiIntegration implements EmiPlugin {

    @Override
    public void register(EmiRegistry registry) {
        registry.addGenericExclusionArea((screen, area) -> {
            for (Rect2i at : ViewerAnswers.areas(screen)) area.accept(new Bounds(at.getX(), at.getY(), at.getWidth(), at.getHeight()));
        });
        registry.addGenericStackProvider((screen, x, y) -> stack(ViewerAnswers.under(screen, x, y)));
        registry.addGenericDragDropHandler(new PageDrops());
        ClientSupportImpl.viewers().set("emi", stack -> {
            if (Minecraft.getInstance().screen instanceof AbstractContainerScreen<?>) EmiApi.displayRecipes(EmiStack.of(stack));
        });
    }

    static EmiStackInteraction stack(@Nullable Object found) {
        EmiStack stack = found instanceof ItemStack item ? EmiStack.of(item)
                : found instanceof FluidAmount fluid ? EmiStack.of(fluid.fluid(), fluid.components(), fluid.amount()) : null;
        return stack != null ? new EmiStackInteraction(stack, null, false) : EmiStackInteraction.EMPTY;
    }

    /** 一覧の材料が表すアイテムか液体。どちらでもなければ null。 */
    static @Nullable Object value(EmiIngredient dragged) {
        if (dragged.isEmpty()) return null;
        EmiStack stack = dragged.getEmiStacks().getFirst();
        if (stack.getKey() instanceof Fluid fluid) return new FluidAmount(fluid, Math.max(1, stack.getAmount()), stack.getComponentChanges());
        return stack.getItemStack().isEmpty() ? null : stack.getItemStack();
    }

    /** 一覧から運んでいる物を、ページへ落とす。 */
    private static final class PageDrops implements EmiDragDropHandler<Screen> {
        private static final int GREEN = 0x8822BB33; // EMI が自分のドロップ先を塗る色

        @Override
        public boolean dropStack(Screen screen, EmiIngredient stack, int x, int y) { return ViewerAnswers.drop(screen, value(stack), x, y); }

        @Override
        public void render(Screen screen, EmiIngredient dragged, GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            if (value(dragged) == null) return;
            for (GhostDropTarget target : ViewerAnswers.targets(screen)) {
                Rect2i at = target.screenBounds();
                graphics.fill(at.getX(), at.getY(), at.getX() + at.getWidth(), at.getY() + at.getHeight(), GREEN);
            }
        }
    }
}
