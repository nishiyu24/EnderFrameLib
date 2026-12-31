package com.nishiyu.enderframelib.devtools.game;

import com.nishiyu.enderframelib.client.ItemSpecs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;

/** 開いている画面の部品と、HUD の層を、木で読む（EF13-16）。どの MOD の画面も、Minecraft の部品の口だけで読める。Minecraft のスレッドだけ。 */
public final class GameTree {
    /** 画面の外の物の印: アイテムの枠のまとまりと、HUD。 */
    public static final String SLOTS = "slots", HUD = "hud";
    /** 部品の入れ子をたどる深さの上限。 */
    private static final int DEEP = 12;
    private static final int SLOT = 16;

    private GameTree() {}

    /** @param layers HUD の層の名前（{@code minecraft:hotbar}。描く順） */
    public static List<GamePart> read(@Nullable Screen screen, List<String> layers) {
        List<GamePart> roots = new ArrayList<>();
        if (screen != null) roots.add(screen(screen));
        if (!layers.isEmpty()) roots.add(new GamePart(HUD, "HUD", "", () -> null, layers.stream().map(name -> new GamePart(HUD + ":" + name, name, "", () -> null, List.of())).toList()));
        return List.copyOf(roots);
    }

    private static GamePart screen(Screen screen) {
        List<GamePart> inside = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (GuiEventListener child : screen.children()) inside.add(part(child, seen, 0));
        for (Object drawn : screen.renderables) { // 押せない、描くだけの部品
            if (seen.contains(drawn)) continue;
            inside.add(drawn instanceof GuiEventListener child ? part(child, seen, 0) : new GamePart(drawn, name(drawn.getClass()), "", () -> null, List.of()));
        }
        if (screen instanceof AbstractContainerScreen<?> container) inside.add(slots(container));
        return new GamePart(screen, name(screen.getClass()), screen.getTitle().getString().strip(), () -> new GamePart.Spot(0, 0, screen.width, screen.height), List.copyOf(inside));
    }

    private static GamePart part(GuiEventListener at, Set<Object> seen, int deep) {
        seen.add(at);
        List<GamePart> inside = new ArrayList<>();
        if (deep < DEEP && at instanceof ContainerEventHandler more) for (GuiEventListener child : more.children()) if (!seen.contains(child)) inside.add(part(child, seen, deep + 1));
        String text = at instanceof EditBox box ? box.getValue() : at instanceof AbstractWidget widget ? widget.getMessage().getString().strip() : inside.stream().map(GamePart::text).filter(each -> !each.isEmpty()).limit(2).collect(Collectors.joining(" · ")); // 一覧の行は、中の部品の字
        return new GamePart(at, name(at.getClass()), text, () -> spot(at), List.copyOf(inside));
    }

    private static @Nullable GamePart.Spot spot(GuiEventListener at) {
        if (at instanceof AbstractWidget widget) return widget.visible ? new GamePart.Spot(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()) : null;
        ScreenRectangle box = at.getRectangle();
        return box.width() <= 0 || box.height() <= 0 ? null : new GamePart.Spot(box.left(), box.top(), box.width(), box.height());
    }

    private static GamePart slots(AbstractContainerScreen<?> screen) {
        List<GamePart> slots = new ArrayList<>();
        for (Slot slot : screen.getMenu().slots) {
            slots.add(new GamePart(slot, "Slot " + slot.index, slot.getItem().isEmpty() ? "" : slot.getItem().getHoverName().getString(),
                    () -> slot.isActive() ? new GamePart.Spot(screen.getGuiLeft() + slot.x, screen.getGuiTop() + slot.y, SLOT, SLOT) : null, List.of()));
        }
        return new GamePart(SLOTS, name(screen.getMenu().getClass()), "", () -> new GamePart.Spot(screen.getGuiLeft(), screen.getGuiTop(), screen.getXSize(), screen.getYSize()), slots);
    }

    /** 点にある物のうち、一番中の、一番小さいもの（画面そのものは、ほかに何も無いとき）。 */
    public static @Nullable GamePart at(List<GamePart> parts, double x, double y) {
        GamePart found = null;
        double least = Double.MAX_VALUE;
        for (GamePart each : parts) {
            GamePart inside = at(each.inside(), x, y);
            GamePart one = inside != null ? inside : each;
            GamePart.Spot spot = one.spot().get();
            if (spot == null || inside == null && !spot.holds(x, y)) continue;
            double size = spot.width() * spot.height();
            if (size > least) continue;
            least = size;
            found = one;
        }
        return found;
    }

    /** 印が {@code at} の物（もう無ければ null）。 */
    public static @Nullable GamePart find(List<GamePart> parts, @Nullable Object at) {
        for (GamePart each : parts) {
            if (each.at().equals(at)) return each;
            GamePart inside = find(each.inside(), at);
            if (inside != null) return inside;
        }
        return null;
    }

    /**
     * 物の中身（名前 → 値。名前は言語の鍵の終わり）。
     *
     * @param mod クラスから、その MOD の ID
     */
    public static Map<String, String> facts(GamePart part, Function<Class<?>, String> mod) {
        Map<String, String> facts = new LinkedHashMap<>();
        Object at = part.at();
        if (at instanceof String name) {
            if (name.startsWith(HUD + ":")) {
                facts.put("name", part.type());
                facts.put("mod", part.type().substring(0, Math.max(0, part.type().indexOf(':'))));
            }
            if (name.equals(SLOTS)) facts.put("count", String.valueOf(part.inside().size()));
        } else {
            facts.put("class", at.getClass().getName());
            Class<?> above = at.getClass().getSuperclass();
            if (above != null && above != Object.class) facts.put("above", above.getName());
            facts.put("mod", mod.apply(at.getClass()));
        }
        GamePart.Spot spot = part.spot().get();
        if (spot != null) facts.put("place", Math.round(spot.x()) + ", " + Math.round(spot.y()) + " · " + Math.round(spot.width()) + " × " + Math.round(spot.height()));
        switch (at) {
            case Screen screen -> {
                facts.put("text", part.text());
                facts.put("pauses", String.valueOf(screen.isPauseScreen()));
            }
            case AbstractWidget widget -> {
                facts.put("text", widget.getMessage().getString());
                if (widget instanceof EditBox box) facts.put("value", box.getValue());
                facts.put("active", String.valueOf(widget.active));
                facts.put("visible", String.valueOf(widget.visible));
                facts.put("focused", String.valueOf(widget.isFocused()));
            }
            case Slot slot -> {
                facts.put("holder", slot.container.getClass().getSimpleName() + " " + slot.getContainerSlot());
                if (!slot.getItem().isEmpty()) {
                    facts.put("item", ItemSpecs.text(slot.getItem()));
                    facts.put("count", slot.getItem().getCount() + " / " + slot.getMaxStackSize(slot.getItem()));
                    facts.put("item_mod", BuiltInRegistries.ITEM.getKey(slot.getItem().getItem()).getNamespace());
                }
            }
            default -> {}
        }
        facts.values().removeIf(String::isBlank);
        return facts;
    }

    /** 型の短い名前（名前の無い型なら、外の型の名前から。26 の {@code Button.Plain} のように、外の型を継いでいれば、外の型も付ける）。 */
    static String name(Class<?> type) {
        String name = type.getSimpleName();
        if (name.isEmpty()) return type.getName().substring(type.getName().lastIndexOf('.') + 1);
        Class<?> outer = type.getEnclosingClass();
        return outer != null && outer.isAssignableFrom(type) ? outer.getSimpleName() + "." + name : name;
    }
}
