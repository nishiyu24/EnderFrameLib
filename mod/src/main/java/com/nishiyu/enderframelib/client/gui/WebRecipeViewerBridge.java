package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.gui.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.core.dom.node.ElementTraits;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.paint.scene.SceneHit;
import com.nishiyu.enderframelib.core.paint.scene.SceneQuery;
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

    /**
     * コンテナ画面内の全除外領域（メインビューポート矩形 + DOM内の {@code <aside>}, {@code <dialog open>},
     * {@code role="complementary"}, {@code data-jei-exclude="true"} 要素）をスクリーン座標系の {@link Rect2i} リストとして返す。
     */
    public static List<Rect2i> getExclusionZones(AbstractEnderContainerScreen<?> screen) {
        List<Rect2i> zones = new ArrayList<>();
        if (screen == null) return zones;

        // レシピビューアは Minecraft のスレッドから聞く: 確定したフレームのシーン（要素の外形と、写した属性 DomValues）から答える（M3f-9b）
        com.nishiyu.enderframelib.client.SessionFrame f = committed(screen.getWebSessionId());
        if (f != null) {
            SceneQuery.forEachElement(f.frame().scene().scene(), f.frame().scene().properties(), loc -> {
                if (!loc.anonymous() && !loc.displayNone() && loc.node() != null && loc.w() > 0 && loc.h() > 0 && isExclusion(loc)) {
                    zones.add(screen.toScreenRect(Math.round(loc.x()), Math.round(loc.y()), Math.round(loc.w()), Math.round(loc.h())));
                }
            });
        }
        if (zones.isEmpty()) {
            zones.add(screen.getWebViewportBounds());
        }
        return zones;
    }

    /** セッションが確定したフレーム（シーンが無ければ null）。 */
    private static com.nishiyu.enderframelib.client.SessionFrame committed(String sessionId) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        com.nishiyu.enderframelib.client.SessionFrame f = session != null ? session.frame() : null;
        return f != null && f.hasScene() ? f : null;
    }

    /** 除外する要素か（属性は写した値、要素名は変わらない節の名前で見る）。 */
    private static boolean isExclusion(com.nishiyu.enderframelib.core.paint.scene.SceneLocation loc) {
        var values = loc.layer().values();
        String tag = loc.node().tag;
        String role = values.attr("role", "");
        return "true".equalsIgnoreCase(values.attr("data-jei-exclude"))
                || "aside".equalsIgnoreCase(tag)
                || ("dialog".equalsIgnoreCase(tag) && values.has("open"))
                || "complementary".equalsIgnoreCase(role)
                || "dialog".equalsIgnoreCase(role);
    }

    /**
     * レシピビューア（JEI/EMI/REI）からアイテムや液体をドラッグ＆ドロップ可能なゴーストスロットターゲット一覧を返す。
     * Web標準の {@code data-dropzone="item"} または {@code data-ghost-slot="true"} 属性を持つ要素を自動検出する。
     */
    public static List<GhostDropTarget> getGhostTargets(AbstractEnderContainerScreen<?> screen) {
        List<GhostDropTarget> targets = new ArrayList<>();
        if (screen == null) return targets;

        com.nishiyu.enderframelib.client.SessionFrame f = committed(screen.getWebSessionId()); // 確定したフレームから（M3f-9b）
        if (f == null) return targets;

        SceneQuery.forEachElement(f.frame().scene().scene(), f.frame().scene().properties(), loc -> {
            HtmlNode domNode = loc.node();
            if (loc.anonymous() || loc.displayNone() || domNode == null || loc.w() <= 0 || loc.h() <= 0) return;
            var values = loc.layer().values();
            boolean isGhostTarget = "true".equalsIgnoreCase(values.attr("data-ghost-slot"))
                    || values.has("data-dropzone")
                    || values.has("data-ghost-item");

            if (isGhostTarget) {
                Rect2i bounds = screen.toScreenRect(Math.round(loc.x()), Math.round(loc.y()), Math.round(loc.w()), Math.round(loc.h()));
                targets.add(new GhostDropTarget(domNode.key(), bounds, screen::acceptGhostIngredientDrop));
            }
        });
        return targets;
    }

    /**
     * 指定したスクリーン座標にあるWeb要素から、レシピ検索対象の {@link ItemStack} または {@link FluidStack} を解決する。
     * {@code src="item:..."} だけでなく、任意のHTML要素の {@code data-item="minecraft:diamond"} や {@code data-fluid="minecraft:water"} にも対応。
     */
    public static Object resolveIngredientAt(String sessionId, double webX, double webY) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return null;
        // 要素と祖先の指定（"item:…" / "fluid:…"）を探すのは論理のスレッド。すぐ答えられなければ確定したフレームの当たった要素の写した属性
        // だけから。品物に直すのはここ（Minecraft のスレッド）。M3f-9b
        List<String> specs = session.answer(() -> {
            SceneHit hit = session.view().hitTest(webX, webY);
            return hit != null ? ingredientSpecs(hit, hit.node() != null ? hit.node() : session.view().findNode(hit.baseId())) : List.of();
        }, () -> {
            SceneHit hit = session.frame() != null ? session.frame().hit(webX, webY) : null;
            return hit != null ? ingredientSpecs(hit, null) : List.of();
        });
        for (String spec : specs) {
            Object found = spec.startsWith("item:") ? parseItemSpec(spec.substring(5)) : parseFluidSpec(spec.substring(6));
            if (found instanceof ItemStack stack && !stack.isEmpty()) return stack;
            if (found instanceof FluidStack fluid && !fluid.isEmpty()) return fluid;
        }
        return null;
    }

    /** 当たった要素（と {@code domNode} があればその祖先）の、品物・液体の指定を前から順に（論理のスレッド。{@code domNode} が null なら写した属性だけ）。 */
    private static List<String> ingredientSpecs(SceneHit hit, HtmlNode domNode) {
        List<String> out = new ArrayList<>();
        HtmlNode hitNode = hit.node();
        if (hitNode != null && ElementTraits.isImage(hitNode.tag)) {
            String src = hit.layer().values().attr("src", "");
            if (src.startsWith("item:") || src.startsWith("fluid:")) out.add(src);
        }
        if (domNode == null) {
            var values = hit.layer().values();
            if (values.has("data-item")) out.add("item:" + values.attr("data-item"));
            if (values.has("data-ghost-item")) out.add("item:" + values.attr("data-ghost-item"));
            if (values.has("data-fluid")) out.add("fluid:" + values.attr("data-fluid"));
            return out;
        }
        for (HtmlNode n = domNode; n != null; n = n.parent()) {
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