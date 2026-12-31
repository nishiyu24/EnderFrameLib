package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtest.container.SampleContainerScreen;
import com.nishiyu.enderframelib.devtest.container.SampleMenu;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import sun.misc.Unsafe;

/** レシピを見る MOD（JEI・EMI・REI）との連携の試験が開く、サンプルのコンテナ画面。ページに聞いた点・落とした物・届いたキーを覚える。 */
public final class ViewerProbe extends SampleContainerScreen {
    public static final String SESSION = "viewer_test";

    /** 的が受けた物（元の材料のまま。名前への解決は Minecraft のレジストリが要るのでゲームの中で見る）。 */
    public final List<Object[]> dropped = new ArrayList<>();
    /** ページにアイテムを聞いた点と、その答え。 */
    public final List<double[]> asked = new ArrayList<>();
    public Object hovered;
    /** 画面に届いたキーの数。 */
    public int keys;

    private ViewerProbe(SampleMenu menu, Inventory inventory) { super(menu, inventory, Component.literal("sample"), SESSION); }

    /** 640×360 の窓に開く。終わったら {@link #close} を呼ぶ。 */
    public static ViewerProbe open() throws ReflectiveOperationException {
        ServerLink.use(a -> {});
        Field f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        Inventory inventory = (Inventory) ((Unsafe) f.get(null)).allocateInstance(Inventory.class);
        Field items = Inventory.class.getDeclaredField("items");
        items.setAccessible(true);
        items.set(inventory, NonNullList.withSize(36, ItemStack.EMPTY));
        ViewerProbe screen = new ViewerProbe(new SampleMenu(null, 1, inventory, new SimpleContainer(SampleMenu.BOX_SLOTS)), inventory);
        screen.width = 640;
        screen.height = 360;
        screen.init();
        SessionTesting.step(session());
        screen.reloadWebUI();
        SessionTesting.step(session());
        return screen;
    }

    public static SessionContext session() { return ClientWebManager.getSession(SESSION); }

    public static void close() {
        ServerLink.use(null);
        ClientWebManager.clearSession(SESSION);
    }

    public void margin(float ratio) {
        setViewportMarginRatio(ratio);
        updateViewportTransform();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        keys++;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void acceptGhostIngredientDrop(String elementId, Object ingredient) { dropped.add(new Object[] {elementId, ingredient}); }

    @Override
    public Object getHoveredWebIngredient(double mouseX, double mouseY) {
        asked.add(new double[] {mouseX, mouseY});
        return hovered;
    }

    public static List<List<Integer>> areas(List<Rect2i> rects) {
        return rects.stream().map(r -> List.of(r.getX(), r.getY(), r.getWidth(), r.getHeight())).toList();
    }

    /** 名前で決めた答えだけを返す、ほかの MOD の型。 */
    public static <T> T fake(Class<T> type, Map<String, Object> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> {
            if (!answers.containsKey(method.getName())) throw new AssertionError("聞かれないはず: " + method.getName());
            return answers.get(method.getName());
        }));
    }
}
