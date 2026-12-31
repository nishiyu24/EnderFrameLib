package com.nishiyu.enderframelib.client.jei;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.gui.ViewerProbe;
import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler.Target;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IClickableIngredient;
import mezz.jei.api.runtime.IScreenHelper;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * JEI との連携（{@link JeiIntegration}）を、JEI の API の型だけで動かす（JEI 本体は無い。本体との組は実機のスクリプト {@code jei}）: ゴーストのドロップ先はページの
 * {@code data-ghost-slot} と同じ外形で、落としたアイテムがページに入る。アイテム・液体でない材料には的を出さない。ポインターの下のページのアイテムを
 * JEI の材料として渡す（ほかの連携と共通の答えは {@code ViewerAnswersTest}、ページの欄に打つ字は {@code PageTypingTest}）。
 */
@ExtendWith(MinecraftTestBootstrap.class)
public class JeiIntegrationTest {
    @AfterEach
    void tearDown() { ViewerProbe.close(); }

    /** JEI が渡す材料（型の名前だけを持つ）。 */
    private record Typed<T>(T value) implements ITypedIngredient<T> {
        @Override
        @SuppressWarnings("unchecked")
        public IIngredientType<T> getType() {
            return () -> (Class<? extends T>) value.getClass();
        }

        @Override
        public T getIngredient() {
            return value;
        }
    }

    @Test
    void ghostTargetsAreThePagesTargetsAndHandTheIngredientToThePage() throws ReflectiveOperationException {
        ViewerProbe screen = ViewerProbe.open();
        PageGhostTargets handler = new PageGhostTargets();
        ItemStack stack = ItemStack.EMPTY; // 試験の JVM ではアイテムを作れない（レジストリ）。ドロップ先を選ぶのは材料の型だけ
        List<Target<ItemStack>> targets = handler.getTargetsTyped(screen, new Typed<>(stack), true);
        List<List<Integer>> areas = targets.stream().map(t -> List.of(t.getArea().getX(), t.getArea().getY(), t.getArea().getWidth(), t.getArea().getHeight())).toList();
        List<List<Integer>> want = screen.getGhostTargets().stream()
                .map(t -> List.of(t.screenBounds().getX(), t.screenBounds().getY(), t.screenBounds().getWidth(), t.screenBounds().getHeight())).toList();
        assertEquals(3, targets.size());
        assertEquals(want, areas);
        targets.get(2).accept(stack);
        assertEquals(1, screen.dropped.size());
        assertEquals("filter-2", screen.dropped.get(0)[0], "落とした的");
        assertSame(stack, screen.dropped.get(0)[1], "材料をそのまま画面へ渡す");
        assertEquals(List.of(), handler.getTargetsTyped(screen, new Typed<>("not an item"), true), "アイテムでも液体でもない材料");
    }

    @Test
    void theClickableIngredientIsWhatThePageHasUnderThePointer() throws ReflectiveOperationException {
        ViewerProbe screen = ViewerProbe.open();
        List<Object> built = new ArrayList<>();
        IClickableIngredientFactory factory = new IClickableIngredientFactory() {
            @Override
            public <T> IBuilder<T> createBuilder(ITypedIngredient<T> typed) {
                return createBuilder(typed.getType(), typed.getIngredient());
            }

            @Override
            public <T> IBuilder<T> createBuilder(IIngredientType<T> type, T ingredient) {
                built.add(ingredient);
                return new IBuilder<>() {
                    @Override
                    public Optional<IClickableIngredient<T>> buildWithArea(int x, int y, int w, int h) {
                        return buildWithArea(new Rect2i(x, y, w, h));
                    }

                    @Override
                    public Optional<IClickableIngredient<T>> buildWithArea(Rect2i area) {
                        Typed<T> typed = new Typed<>(ingredient);
                        return Optional.of(new IClickableIngredient<>() {
                            @Override
                            public ITypedIngredient<T> getTypedIngredient() {
                                return typed;
                            }

                            @Override
                            public Rect2i getArea() {
                                return area;
                            }
                        });
                    }
                };
            }
        };
        // アイテムの有無と強調の四角はページの答え（getHoveredWebIngredient）で決まる。アイテムそのものの解決はゲームの中で確かめる
        screen.hovered = null;
        assertTrue(PageIngredients.under(screen, factory, 101.4, 57.6).isEmpty(), "アイテムの無い所");
        screen.hovered = ItemStack.EMPTY;
        assertTrue(PageIngredients.under(screen, factory, 101.4, 57.6).isEmpty(), "空のアイテム");
        screen.hovered = "minecraft:diamond";
        assertTrue(PageIngredients.under(screen, factory, 101.4, 57.6).isEmpty(), "アイテムでも液体でもない答え");
        assertTrue(PageIngredients.under(null, factory, 101.4, 57.6).isEmpty(), "画面が無い");
        assertEquals(List.of(), built);
        assertEquals(3, screen.asked.size());
        assertEquals(List.of(101.4, 57.6), List.of(screen.asked.get(0)[0], screen.asked.get(0)[1]), "JEI が渡した GUI の座標のままページに聞く");
    }

    /** JEI は全ての登録のドロップ先を重ねて塗り、落としたときに受ける相手も選べないので、MOD の作者のドロップ先と重なる所はこちらが出さない。 */
    @Test
    void theAuthorsOwnTargetsComeFirst() throws ReflectiveOperationException {
        ViewerProbe screen = ViewerProbe.open();
        Rect2i second = screen.getGhostTargets().get(1).screenBounds();
        PageGhostTargets handler = new PageGhostTargets();
        IGhostIngredientHandler<ViewerProbe> author = new IGhostIngredientHandler<>() {
            @Override
            public <I> List<Target<I>> getTargetsTyped(ViewerProbe gui, ITypedIngredient<I> ingredient, boolean doStart) {
                return List.of(new Target<>() {
                    @Override public Rect2i getArea() { return second; }
                    @Override public void accept(I got) {}
                });
            }

            @Override public void onComplete() {}
        };
        handler.screens(ViewerProbe.fake(IScreenHelper.class, Map.of("getGhostIngredientHandlers", List.of(author, handler))));
        List<Rect2i> left = handler.getTargetsTyped(screen, new Typed<>(ItemStack.EMPTY), true).stream().map(Target::getArea).toList();
        assertEquals(ViewerProbe.areas(List.of(screen.getGhostTargets().get(0).screenBounds(), screen.getGhostTargets().get(2).screenBounds())), ViewerProbe.areas(left));
        handler.screens(null);
        assertEquals(3, handler.getTargetsTyped(screen, new Typed<>(ItemStack.EMPTY), true).size(), "JEI が止まった後");
    }

    /** ページを縮めても広げても、横に描くほかの MOD には、窓の中でページが占める大きさを答える。 */
    @Test
    void otherModsSeeTheSizeInTheWindow() throws ReflectiveOperationException {
        ViewerProbe screen = ViewerProbe.open();
        for (float margin : new float[] {0.3f, 0.9f}) {
            screen.margin(margin);
            Rect2i page = screen.getWebViewportBounds();
            assertEquals(List.of(page.getX(), page.getY(), page.getWidth(), page.getHeight()),
                    List.of(screen.getGuiLeft(), screen.getGuiTop(), screen.getXSize(), screen.getYSize()));
            assertEquals(margin * 360, screen.getYSize(), 1.0, "高さは窓の " + margin);
        }
    }
}
