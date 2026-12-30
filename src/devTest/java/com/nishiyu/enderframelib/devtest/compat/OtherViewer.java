package com.nishiyu.enderframelib.devtest.compat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * EMI か REI の、{@link ViewerCheck} が触る所（検索の欄、ポインターの下の材料、液体を落とす）。Minecraft の版によっては組むときに無いので、
 * 名前で呼ぶ。JEI は {@link JeiCheck} が見る。
 */
abstract class OtherViewer {
    static @Nullable OtherViewer loaded() {
        if (ModList.get().isLoaded("emi")) return new Emi();
        return ModList.get().isLoaded("roughlyenoughitems") ? new Rei() : null;
    }

    /** 検索の欄の真ん中（GUI の座標）。 */
    abstract double[] searchAt() throws ReflectiveOperationException;

    abstract String searched() throws ReflectiveOperationException;

    abstract void search(String text) throws ReflectiveOperationException;

    /** この位置で、相手がレシピを引く材料の名前。 */
    abstract String under(Screen screen, double[] at) throws ReflectiveOperationException;

    /** 水を、一覧から運んできたように落とす。 */
    abstract boolean dropWater(Screen screen, double[] at) throws ReflectiveOperationException;

    private static Class<?> type(String name) throws ReflectiveOperationException { return Class.forName(name); }

    /** {@code on} の公開の型 {@code type} から、引数の数で選んで呼ぶ。 */
    private static Object call(Class<?> type, @Nullable Object on, String name, Object... args) throws ReflectiveOperationException {
        for (Method m : type.getMethods()) if (m.getName().equals(name) && m.getParameterCount() == args.length) return m.invoke(on, args);
        throw new NoSuchMethodException(type.getName() + "#" + name);
    }

    private static final class Emi extends OtherViewer {
        private static EditBox box() throws ReflectiveOperationException { return (EditBox) type("dev.emi.emi.screen.EmiScreenManager").getField("search").get(null); }

        @Override double[] searchAt() throws ReflectiveOperationException { return new double[] {box().getX() + box().getWidth() / 2.0, box().getY() + box().getHeight() / 2.0}; }

        @Override String searched() throws ReflectiveOperationException { return box().getValue(); }

        @Override void search(String text) throws ReflectiveOperationException { box().setValue(text); }

        @Override
        String under(Screen screen, double[] at) throws ReflectiveOperationException {
            Object found = call(type("dev.emi.emi.api.EmiApi"), null, "getHoveredStack", (int) at[0], (int) at[1], true);
            List<?> stacks = (List<?>) call(type("dev.emi.emi.api.stack.EmiIngredient"), call(found.getClass(), found, "getStack"), "getEmiStacks");
            return stacks.isEmpty() ? "" : String.valueOf(call(type("dev.emi.emi.api.stack.EmiStack"), stacks.get(0), "getId"));
        }

        @Override
        boolean dropWater(Screen screen, double[] at) throws ReflectiveOperationException {
            Object water = type("dev.emi.emi.api.stack.EmiStack").getMethod("of", Fluid.class).invoke(null, Fluids.WATER);
            return (boolean) call(type("dev.emi.emi.registry.EmiDragDropHandlers"), null, "dropStack", screen, water, (int) at[0], (int) at[1]);
        }
    }

    private static final class Rei extends OtherViewer {
        private static final String API = "me.shedaniel.rei.api.";

        private static Object box() throws ReflectiveOperationException {
            Class<?> runtime = type(API + "client.REIRuntime");
            return call(runtime, call(runtime, null, "getInstance"), "getSearchTextField");
        }

        private static double number(Object of, String field) throws ReflectiveOperationException {
            Field f = of.getClass().getField(field);
            return f.getInt(of);
        }

        @Override
        double[] searchAt() throws ReflectiveOperationException {
            Object at = call(type(API + "client.gui.widgets.WidgetWithBounds"), box(), "getBounds");
            return new double[] {number(at, "x") + number(at, "width") / 2, number(at, "y") + number(at, "height") / 2};
        }

        @Override String searched() throws ReflectiveOperationException { return (String) call(type(API + "client.gui.widgets.TextField"), box(), "getText"); }

        @Override void search(String text) throws ReflectiveOperationException { call(type(API + "client.gui.widgets.TextField"), box(), "setText", text); }

        private static Object point(double[] at) throws ReflectiveOperationException {
            return type("me.shedaniel.math.Point").getConstructor(int.class, int.class).newInstance((int) at[0], (int) at[1]);
        }

        private static Object registry() throws ReflectiveOperationException { return call(type(API + "client.registry.screen.ScreenRegistry"), null, "getInstance"); }

        @Override
        String under(Screen screen, double[] at) throws ReflectiveOperationException {
            Object stack = call(type(API + "client.registry.screen.ScreenRegistry"), registry(), "getFocusedStack", screen, point(at));
            return stack == null ? "" : String.valueOf(call(type(API + "common.entry.EntryStack"), stack, "getIdentifier"));
        }

        @Override
        boolean dropWater(Screen screen, double[] at) throws ReflectiveOperationException {
            Object water = type(API + "common.util.EntryStacks").getMethod("of", Fluid.class).invoke(null, Fluids.WATER);
            Class<?> visitor = type(API + "client.gui.drag.DraggableStackVisitor"), context = type(API + "client.gui.drag.DraggingContext"), carried = type(API + "client.gui.drag.DraggableStack");
            Object dragging = answers(context, Map.of("getScreen", screen, "getCurrentPosition", point(at))), stack = answers(carried, Map.of("getStack", water));
            for (Object each : (Iterable<?>) call(type(API + "client.registry.screen.ScreenRegistry"), registry(), "getDraggableComponentVisitors")) {
                if (!visitor.isInstance(each) || !each.getClass().getName().startsWith("com.nishiyu.")) continue;
                return "ACCEPTED".equals(String.valueOf(visitor.getMethod("acceptDraggedStack", context, carried).invoke(each, dragging, stack)));
            }
            return false;
        }

        private static Object answers(Class<?> type, Map<String, Object> answers) {
            return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> answers.get(method.getName()));
        }
    }
}
