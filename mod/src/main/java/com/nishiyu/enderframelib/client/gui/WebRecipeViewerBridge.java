package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.gui.AbstractEnderContainerScreen;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;

/**
 * JEI / REI / EMI などのレシピビューアMODと、Web標準DOM要素をシームレスに統合するブリッジヘルパー。
 * <ul>
 *   <li><b>Exclusion Zones (除外領域)</b>: {@code role="complementary"}, {@code role="dialog"}, {@code <aside>}, {@code <dialog open>}, または {@code data-jei-exclude="true"} を持つDOM要素のスクリーン矩形を自動収集。</li>
 *   <li><b>Ghost Slot / Drag &amp; Drop Target</b>: {@code data-dropzone="item"} または {@code data-ghost-slot="true"} を持つDOM要素へのアイテム/液体ドラッグ＆ドロップを受け入れ。</li>
 *   <li><b>Ingredient Under Mouse</b>: {@code data-item}, {@code data-fluid}, または {@code item:...} / {@code fluid:...} 画像要素から、ホバー中の {@link ItemStack} / {@link FluidStack} を解決。</li>
 * </ul>
 */
public class WebRecipeViewerBridge {

    public record GhostDropTarget(
            String elementId,
            Rect2i screenBounds,
            BiConsumer<String, Object> onDropHandler
    ) {
        public void accept(Object ingredient) {
            if (onDropHandler != null) {
                onDropHandler.accept(elementId, ingredient);
            }
        }
    }

    /** 要素の外形（CSS px）と、ゴーストの的なら id（論理の側で公開の DOM から集めた値）。 */
    private record Box(String id, int x, int y, int w, int h) {}

    /** 除外する要素・ゴーストの的のセレクター。 */
    private static final String EXCLUSIONS = "aside, dialog[open], [role=complementary], [role=dialog], [data-jei-exclude=true]";
    private static final String GHOST_TARGETS = "[data-ghost-slot=true], [data-dropzone], [data-ghost-item]";

    /**
     * 文書の中でセレクター {@code selector} に合う、見えている要素の外形（論理の側で集める。すぐ答えられなければ空）。レシピビューアは
     * Minecraft のスレッドから聞く（M6f-7C: 以前は確定したフレームのシーンを走査していた）。
     */
    private static List<Box> boxes(AbstractEnderContainerScreen<?> screen, String selector) {
        SessionContext session = ClientWebManager.getSession(screen.getWebSessionId());
        if (session == null) return List.of();
        return screen.recipeBoxes.get(session, selector);
    }

    /**
     * 画面ごとの、前に集めた外形（セレクターごと。確定したフレームが変わるまで使い回す。レシピビューアは毎フレーム聞くので、文書の走査は
     * フレームが変わったときだけ）。Minecraft のスレッドだけが読み書きする。
     */
    static final class BoxCache {
        private record Cached(SessionContext session, long frame, List<Box> boxes) {}

        private final java.util.Map<String, Cached> bySelector = new java.util.HashMap<>();

        List<Box> get(SessionContext session, String selector) {
            var committed = session.frame().committed();
            long frame = committed != null ? committed.frameNumber() : -1;
            Cached cached = bySelector.get(selector);
            if (cached != null && cached.frame() == frame && cached.session() == session) return cached.boxes();
            List<Box> fresh = collect(session, selector);
            if (fresh != null) bySelector.put(selector, new Cached(session, frame, fresh));
            return fresh != null ? fresh : cached != null ? cached.boxes() : List.of();
        }
    }

    /** 論理の側で集める（すぐ答えられなければ null）。 */
    private static List<Box> collect(SessionContext session, String selector) {
        return session.answer(() -> {
            List<Box> out = new ArrayList<>();
            var found = session.dom().querySelectorAll(selector);
            for (int i = 0, n = found.getLength(); i < n; i++) {
                if (!(found.item(i) instanceof Element el)) continue;
                DOMRect r = el.getBoundingClientRect();
                if (r.getWidth() <= 0 || r.getHeight() <= 0) continue;
                out.add(new Box(el.getId(), (int) Math.round(r.getX()), (int) Math.round(r.getY()),
                        (int) Math.round(r.getWidth()), (int) Math.round(r.getHeight())));
            }
            return List.copyOf(out);
        }, () -> null);
    }

    /**
     * コンテナ画面内の全除外領域（メインビューポート矩形 + DOM内の {@code <aside>}, {@code <dialog open>},
     * {@code role="complementary"}, {@code data-jei-exclude="true"} 要素）をスクリーン座標系の {@link Rect2i} リストとして返す。
     */
    public static List<Rect2i> getExclusionZones(AbstractEnderContainerScreen<?> screen) {
        List<Rect2i> zones = new ArrayList<>();
        if (screen == null) return zones;
        for (Box b : boxes(screen, EXCLUSIONS)) zones.add(screen.toScreenRect(b.x(), b.y(), b.w(), b.h()));
        if (zones.isEmpty()) zones.add(screen.getWebViewportBounds());
        return zones;
    }

    /**
     * レシピビューア（JEI/EMI/REI）からアイテムや液体をドラッグ＆ドロップ可能なゴーストスロットターゲット一覧を返す。
     * Web標準の {@code data-dropzone="item"} または {@code data-ghost-slot="true"} 属性を持つ要素を自動検出する。
     */
    public static List<GhostDropTarget> getGhostTargets(AbstractEnderContainerScreen<?> screen) {
        List<GhostDropTarget> targets = new ArrayList<>();
        if (screen == null) return targets;
        for (Box b : boxes(screen, GHOST_TARGETS)) {
            if (b.id().isEmpty()) continue;
            targets.add(new GhostDropTarget(b.id(), screen.toScreenRect(b.x(), b.y(), b.w(), b.h()), screen::acceptGhostIngredientDrop));
        }
        return targets;
    }

    /**
     * 指定したスクリーン座標にあるWeb要素から、レシピ検索対象の {@link ItemStack} または {@link FluidStack} を解決する。
     * {@code src="item:..."} だけでなく、任意のHTML要素の {@code data-item="minecraft:diamond"} や {@code data-fluid="minecraft:water"} にも対応。
     */
    public static Object resolveIngredientAt(String sessionId, double webX, double webY) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return null;
        var hit = session.input().hitAt(webX, webY).orElse(null); // 描いたフレームの当たり
        if (hit == null) return null;
        // 要素と祖先の指定（"item:…" / "fluid:…"）を探すのは論理の側。すぐ答えられなければ無し。品物に直すのはここ（Minecraft のスレッド）
        List<String> specs = session.answer(() -> ingredientSpecs(session.view().elements().resolve(hit.element()).orElse(null)), List::of);
        for (String spec : specs) {
            Object found = spec.startsWith("item:") ? parseItemSpec(spec.substring(5)) : parseFluidSpec(spec.substring(6));
            if (found instanceof ItemStack stack && !stack.isEmpty()) return stack;
            if (found instanceof FluidStack fluid && !fluid.isEmpty()) return fluid;
        }
        return null;
    }

    /** 要素 {@code el} と祖先の、品物・液体の指定を前から順に（論理の側。公開の DOM）。 */
    private static List<String> ingredientSpecs(Element el) {
        List<String> out = new ArrayList<>();
        if (el == null) return out;
        if ("img".equalsIgnoreCase(el.getLocalName())) {
            String src = el.getAttribute("src");
            if (src != null && (src.startsWith("item:") || src.startsWith("fluid:"))) out.add(src);
        }
        for (Element n = el; n != null; n = n.getParentElement()) {
            if (n.hasAttribute("data-item")) out.add("item:" + n.getAttribute("data-item"));
            if (n.hasAttribute("data-ghost-item")) out.add("item:" + n.getAttribute("data-ghost-item"));
            if (n.hasAttribute("data-fluid")) out.add("fluid:" + n.getAttribute("data-fluid"));
        }
        return out;
    }

    public static ItemStack parseItemSpec(String rawSpec) {
        if (rawSpec == null || rawSpec.isBlank()) return ItemStack.EMPTY;
        try {
            String clean = rawSpec.split("\\*")[0].trim();
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(clean));
            if (item != Items.AIR) {
                return new ItemStack(item);
            }
        } catch (Exception ignored) {
        }
        return ItemStack.EMPTY;
    }

    public static FluidStack parseFluidSpec(String rawSpec) {
        if (rawSpec == null || rawSpec.isBlank()) return FluidStack.EMPTY;
        try {
            Fluid fluid = BuiltInRegistries.FLUID.get(ResourceLocation.parse(rawSpec.trim()));
            if (fluid != Fluids.EMPTY) {
                return new FluidStack(fluid, 1000);
            }
        } catch (Exception ignored) {
        }
        return FluidStack.EMPTY;
    }
}