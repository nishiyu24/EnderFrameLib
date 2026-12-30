package com.nishiyu.enderframelib.client.jei;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtest.container.SampleContainerScreen;
import com.nishiyu.enderframelib.devtest.container.SampleMenu;
import io.github.bulixengine.web.HTMLInputElement;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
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
import mezz.jei.api.runtime.IIngredientListOverlay;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.api.runtime.IScreenHelper;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.lwjgl.glfw.GLFW;
import sun.misc.Unsafe;

/**
 * JEI との連携（{@link JeiIntegration}）を、JEI の API の型だけで動かす（JEI 本体は無い。本体との組は実機の台本 {@code jei}）: ゴーストの的は頁の
 * {@code data-ghost-slot} と同じ外形で、落とした品物が頁に入る。品物・液体でない材料には的を出さない。ポインターの下の頁の品物を
 * JEI の材料として渡す。頁の欄に打つ字は、JEI より先に頁へ入る。
 */
@ExtendWith(MinecraftTestBootstrap.class)
public class JeiIntegrationTest {
    private static final String SESSION = "jei_test";

    @AfterEach
    void tearDown() {
        ClientScreenInteractionManager.setServerSender(null);
        ClientWebManager.clearSession(SESSION);
    }

    /** 画面を開く口。 */
    static final class Probe extends SampleContainerScreen {
        Probe(SampleMenu menu, Inventory inventory) {
            super(menu, inventory, Component.literal("sample"), SESSION);
        }

        /** 的が受けた品物（元の材料のまま。名前への解決は Minecraft のレジストリが要るのでゲームの中で見る）。 */
        final List<Object[]> dropped = new ArrayList<>();
        /** 頁に品物を聞いた点と、その答え。 */
        final List<double[]> asked = new ArrayList<>();
        Object hovered;
        /** 画面に届いたキーの数。 */
        int keys;

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            keys++;
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        void margin(float ratio) {
            setViewportMarginRatio(ratio);
            updateViewportTransform();
        }

        void open(int w, int h) {
            this.width = w;
            this.height = h;
            init();
        }

        @Override
        public void acceptGhostIngredientDrop(String elementId, Object ingredient) {
            dropped.add(new Object[]{elementId, ingredient});
        }

        @Override
        public Object getHoveredWebIngredient(double mouseX, double mouseY) {
            asked.add(new double[]{mouseX, mouseY});
            return hovered;
        }
    }

    private static Probe open() throws ReflectiveOperationException {
        ClientScreenInteractionManager.setServerSender(a -> {});
        Field f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        Inventory inventory = (Inventory) ((Unsafe) f.get(null)).allocateInstance(Inventory.class);
        Field items = Inventory.class.getDeclaredField("items");
        items.setAccessible(true);
        items.set(inventory, NonNullList.withSize(36, ItemStack.EMPTY));
        Probe screen = new Probe(new SampleMenu(null, 1, inventory, new SimpleContainer(SampleMenu.BOX_SLOTS)), inventory);
        screen.open(640, 360);
        SessionContext session = ClientWebManager.getSession(SESSION);
        SessionTesting.step(session);
        screen.reloadWebUI();
        SessionTesting.step(session);
        return screen;
    }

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

    private static List<List<Integer>> areas(List<Rect2i> rects) {
        return rects.stream().map(r -> List.of(r.getX(), r.getY(), r.getWidth(), r.getHeight())).toList();
    }

    @Test
    void ghostTargetsAreThePagesTargetsAndHandTheIngredientToThePage() throws ReflectiveOperationException {
        Probe screen = open();
        PageGhostTargets handler = new PageGhostTargets();
        ItemStack stack = ItemStack.EMPTY; // 試験の JVM では品物を作れない（レジストリ）。的を選ぶのは材料の型だけ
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
        assertEquals(List.of(), handler.getTargetsTyped(screen, new Typed<>("not an item"), true), "品物でも液体でもない材料");
    }

    @Test
    void theClickableIngredientIsWhatThePageHasUnderThePointer() throws ReflectiveOperationException {
        Probe screen = open();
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
        // 品物の有無と強調の四角は頁の答え（getHoveredWebIngredient）で決まる。品物そのものの解決はゲームの中で確かめる
        screen.hovered = null;
        assertTrue(PageIngredients.under(screen, factory, 101.4, 57.6).isEmpty(), "品物の無い所");
        screen.hovered = ItemStack.EMPTY;
        assertTrue(PageIngredients.under(screen, factory, 101.4, 57.6).isEmpty(), "空の品物");
        screen.hovered = "minecraft:diamond";
        assertTrue(PageIngredients.under(screen, factory, 101.4, 57.6).isEmpty(), "品物でも液体でもない答え");
        assertTrue(PageIngredients.under(null, factory, 101.4, 57.6).isEmpty(), "画面が無い");
        assertEquals(List.of(), built);
        assertEquals(3, screen.asked.size());
        assertEquals(List.of(101.4, 57.6), List.of(screen.asked.get(0)[0], screen.asked.get(0)[1]), "JEI が渡した GUI の座標のまま頁に聞く");
        assertEquals(areas(screen.getWebExclusionZones()), areas(new JeiIntegration.PageAreas().getGuiExtraAreas(screen)), "除外領域は頁の答え");
    }

    /** JEI は全ての登録の的を重ねて塗り、落としたときに受ける相手も選べないので、MOD の作者の的と重なる所はこちらが出さない。 */
    @Test
    void theAuthorsOwnTargetsComeFirst() throws ReflectiveOperationException {
        Probe screen = open();
        Rect2i second = screen.getGhostTargets().get(1).screenBounds();
        PageGhostTargets handler = new PageGhostTargets();
        IGhostIngredientHandler<Probe> author = new IGhostIngredientHandler<>() {
            @Override
            public <I> List<Target<I>> getTargetsTyped(Probe gui, ITypedIngredient<I> ingredient, boolean doStart) {
                return List.of(new Target<>() {
                    @Override public Rect2i getArea() { return second; }
                    @Override public void accept(I got) {}
                });
            }

            @Override public void onComplete() {}
        };
        handler.screens(fake(IScreenHelper.class, Map.of("getGhostIngredientHandlers", List.of(author, handler))));
        List<Rect2i> left = handler.getTargetsTyped(screen, new Typed<>(ItemStack.EMPTY), true).stream().map(Target::getArea).toList();
        assertEquals(areas(List.of(screen.getGhostTargets().get(0).screenBounds(), screen.getGhostTargets().get(2).screenBounds())), areas(left));
        handler.screens(null);
        assertEquals(3, handler.getTargetsTyped(screen, new Typed<>(ItemStack.EMPTY), true).size(), "JEI が止まった後");
    }

    @Test
    void keysTypedInAFieldOfThePageGoToThePageBeforeJei() throws ReflectiveOperationException {
        Probe screen = open();
        assertFalse(press(screen, GLFW.GLFW_KEY_R, false), "欄の外の R は JEI へ");
        assertEquals(0, screen.keys);
        SessionContext session = ClientWebManager.getSession(SESSION);
        ((HTMLInputElement) session.element("ime-field")).focus();
        SessionTesting.step(session);
        assertTrue(press(screen, GLFW.GLFW_KEY_R, false), "欄に打つ R は JEI へ渡さない");
        assertEquals(1, screen.keys, "頁には 1 度だけ届く");
        assertFalse(press(screen, GLFW.GLFW_KEY_R, true), "JEI の検索の欄を編集している間は JEI へ");
        assertEquals(1, screen.keys);
    }

    /** ほかの MOD の画面に置いた頁（EF8-7）も、JEI の一覧が避け、欄に打つ字を JEI に取られない。 */
    @Test
    void aPageOnAnotherScreenIsAvoidedAndKeepsItsKeys() {
        List<GuiEventListener> children = new ArrayList<>();
        Screen other = new Screen(Component.literal("other")) {
            @Override public List<? extends GuiEventListener> children() { return children; }
        };
        EnderPageWidget part = new EnderPageWidget(other, SESSION, 200, 20, 80, 60);
        children.add(part);
        SessionContext session = ClientWebManager.getSession(SESSION);
        session.loadLocalHtml("<body style='margin:0'><input id=f></body>", 80, 60);
        SessionTesting.step(session);
        assertEquals(List.of(List.of(200, 20, 80, 60)), areas(PageIngredients.areas(other)));

        part.focusWebInput("f", "");
        SessionTesting.step(session);
        other.setFocused(part);
        assertTrue(press(other, GLFW.GLFW_KEY_R, false), "欄に打つ R は JEI へ渡さない");
        assertFalse(press(other, GLFW.GLFW_KEY_R, true), "JEI の検索の欄を編集している間は JEI へ");
        assertFalse(press(other, GLFW.GLFW_KEY_ESCAPE, false), "Esc は PageParts が受ける");
        assertTrue(part.support().editing());
    }

    /** JEI より先に、キーを見せる。JEI へ渡さなければ true。 */
    private static boolean press(Screen screen, int key, boolean searching) {
        IJeiRuntime jei = fake(IJeiRuntime.class, Map.of("getIngredientListOverlay", fake(IIngredientListOverlay.class, Map.of("hasKeyboardFocus", searching))));
        ScreenEvent.KeyPressed.Pre event = new ScreenEvent.KeyPressed.Pre(screen, key, 0, 0);
        JeiIntegration.keyPressed(jei, event);
        return event.isCanceled();
    }

    /** 名前で決めた答えだけを返す JEI。 */
    private static <T> T fake(Class<T> type, Map<String, Object> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> {
            if (!answers.containsKey(method.getName())) throw new AssertionError("聞かれないはず: " + method.getName());
            return answers.get(method.getName());
        }));
    }

    /** 頁を縮めても広げても、横に描くほかの MOD には、窓の中で頁が占める大きさを答える。 */
    @Test
    void otherModsSeeTheSizeInTheWindow() throws ReflectiveOperationException {
        Probe screen = open();
        for (float margin : new float[] {0.3f, 0.9f}) {
            screen.margin(margin);
            Rect2i page = screen.getWebViewportBounds();
            assertEquals(List.of(page.getX(), page.getY(), page.getWidth(), page.getHeight()),
                    List.of(screen.getGuiLeft(), screen.getGuiTop(), screen.getXSize(), screen.getYSize()));
            assertEquals(margin * 360, screen.getYSize(), 1.0, "高さは窓の " + margin);
        }
    }
}
