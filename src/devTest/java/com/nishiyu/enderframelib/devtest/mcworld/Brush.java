package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * 本物の HUD と画面が描く命令の受け口。GL へは出さず、ページに置く物 {@link Mark} の並びにする。塗りは塗りのまま、文字は {@link Pen} から文字のまま、
 * 絵とアイテムは {@link Stamps} の絵 1 枚として受ける。名指しで受けない描き方は {@link Strokes} が姿にまとめる。
 */
final class Brush extends GuiGraphics {
    /** GUI の座標での、アイテムの絵の外側の余白（枠からはみ出す模型がある）。 */
    private static final int EDGE = 4;
    /** これより大きく広げる絵は、小さく描いて CSS で広げる（画素の数。本物も線形に広げる、画面いっぱいの絵）。 */
    private static final int WIDE = 512, SMALL = 256;
    /** 明るい所ほど、下の絵を暗くする絵（画面の周りの陰と、エンドの終わりの画面の陰）。 */
    private static final Set<ResourceLocation> SHADES = Set.of(ResourceLocation.withDefaultNamespace("textures/misc/vignette.png"), ResourceLocation.withDefaultNamespace("textures/misc/credits_vignette.png"));
    /** 下の絵の色を裏返す絵。 */
    private static final Set<ResourceLocation> INVERTED = Set.of(ResourceLocation.withDefaultNamespace("hud/crosshair"), ResourceLocation.withDefaultNamespace("hud/crosshair_attack_indicator_full"),
            ResourceLocation.withDefaultNamespace("hud/crosshair_attack_indicator_background"), ResourceLocation.withDefaultNamespace("hud/crosshair_attack_indicator_progress"));
    /** 見た目を変えない成分（耐久の棒は別に描かれる）。 */
    private static final Set<DataComponentType<?>> UNSEEN = Set.of(DataComponents.DAMAGE, DataComponents.CUSTOM_NAME, DataComponents.LORE, DataComponents.REPAIR_COST, DataComponents.ITEM_NAME);

    // 同じ絵かどうかの見分け
    private record Sprite(ResourceLocation at, int w, int h) { }

    private record Cut(ResourceLocation at, int tw, int th, int u, int v, int w, int h) { }

    private record Sheet(ResourceLocation at, int w, int h, float u, float v, int uw, int vh, int tw, int th) { }

    private record Icon(ResourceLocation atlas, ResourceLocation at, int w, int h) { }

    /** アイテムの見た目。模型（時計の針・引いた弓などで替わる）と、見た目に関わる成分で決まる。 */
    private record Look(Item item, DataComponentPatch parts, BakedModel model) { }

    private record Veiled(Object look, int color) { }

    private record Shown(Object what, int scale, int tint) { }

    private record Shape(long mark, Mark.Box box, int scale) { }

    private final Minecraft mc;
    private final Stamps stamps;
    private final Strokes strokes;
    private final int scale;
    private final Mark.Box all;
    private final List<Mark> marks = new ArrayList<>();
    /** {@link #marks} と同じ並びの、レイヤーを見る所と奥行き。 */
    private final List<Mark.Box> areas = new ArrayList<>();
    private final FloatArrayList depths = new FloatArrayList();
    private final Deque<Mark.Box> clips = new ArrayDeque<>();
    private int figures;
    private boolean whole = true;
    /** 最後に描いたアイテム（レシピ帳の、足りないアイテムの白い膜を重ねる相手）。 */
    @Nullable
    private Look last;
    @Nullable
    private ItemStack lastStack;
    private int lastX, lastY;

    /** @param scale GUI の 1 目盛りの画素 */
    Brush(Minecraft mc, Stamps stamps, Strokes strokes, int scale) {
        super(mc, strokes);
        this.mc = mc;
        this.stamps = stamps;
        this.strokes = strokes;
        this.scale = scale;
        this.all = new Mark.Box(0, 0, mc.getWindow().getWidth(), mc.getWindow().getHeight());
        strokes.take();
        strokes.to = this;
    }

    /** 描き終えた物。 */
    List<Mark> done() {
        flush();
        strokes.to = null;
        return marks;
    }

    /** 要る絵が全て揃っているか。 */
    boolean whole() { return whole; }

    // ------------------------------------------------------------------ 並べる

    /** GUI の座標の四角形を、画素の場所へ。 */
    private Mark.Box box(float x, float y, float w, float h) {
        Matrix4f m = pose().last().pose();
        return new Mark.Box((m.m00() * x + m.m30()) * scale, (m.m11() * y + m.m31()) * scale, m.m00() * w * scale, m.m11() * h * scale);
    }

    private float depth(float z) { return pose().last().pose().m22() * z + pose().last().pose().m32(); }

    /**
     * 並びへ足す。後から描いた物が上だが、奥行きを比べる描き方では、先に描いたもっと手前の物の下へ入れる。比べない物は奥行きを残さない。
     *
     * @param tested 奥行きを比べるか。塗り・文字・アイテムは {@code RenderType} が決める。絵は、そのときの GL の状態のまま描かれる（{@link #drawn}）
     */
    private void add(Mark mark, Mark.Box area, float z, boolean tested) {
        int at = marks.size();
        for (int i = at - 1; tested && i >= 0; i--) {
            if (!areas.get(i).meets(area)) continue;
            if (depths.getFloat(i) <= z + 0.01f) break;
            at = i;
        }
        marks.add(at, mark);
        areas.add(at, area);
        depths.add(at, tested ? z : -Float.MAX_VALUE);
    }

    /** {@code RenderType} で描く物は、描き終えると奥行きを比べない状態へ戻す。次に描く絵はそれを引き継ぐ。 */
    private static void drawn() { RenderSystem.disableDepthTest(); }

    /** 見える所の、切り抜き（切り抜かなければ {@link #all}、見えなければ null）。 */
    @Nullable
    private Mark.Box window(Mark.Box b) {
        Mark.Box in = clips.isEmpty() ? all : clips.peekLast();
        return b.cut(in) == null ? null : b.within(in) ? all : in;
    }

    @Nullable
    private Mark.Box clip(Mark.Box window) { return window == all ? null : window; }

    private static int tint(int argb) {
        float[] c = RenderSystem.getShaderColor();
        if (c[0] == 1 && c[1] == 1 && c[2] == 1 && c[3] == 1) return argb;
        return part(argb >>> 24, c[3]) << 24 | part(argb >> 16 & 255, c[0]) << 16 | part(argb >> 8 & 255, c[1]) << 8 | part(argb & 255, c[2]);
    }

    private static int part(int v, float by) { return Math.clamp(Math.round(v * by), 0, 255); }

    // ------------------------------------------------------------------ 塗り

    @Override
    public void fill(RenderType type, int x0, int y0, int x1, int y1, int z, int color) {
        int l = Math.min(x0, x1), t = Math.min(y0, y1), r = Math.max(x0, x1), b = Math.max(y0, y1);
        if (type == RenderType.guiGhostRecipeOverlay()) {
            veil(l, t, color);
        } else if (type == RenderType.guiTextHighlight()) {
            paint(l, t, r, b, z, -1, -1, false, Mark.Mix.DIFFER);
            paint(l, t, r, b, z, color, color, false, Mark.Mix.LIGHTEN);
        } else {
            fillGradient(type, l, t, r, b, color, color, z);
        }
    }

    @Override
    public void fillGradient(RenderType type, int x0, int y0, int x1, int y1, int from, int to, int z) { paint(x0, y0, x1, y1, z, from, to, type != RenderType.guiOverlay(), Mark.Mix.OVER); }

    private void paint(int x0, int y0, int x1, int y1, int z, int from, int to, boolean tested, Mark.Mix mix) {
        from = tint(from);
        to = tint(to);
        if (tested) drawn();
        if (x1 <= x0 || y1 <= y0 || (from | to) >>> 24 == 0) return;
        Mark.Box b = box(x0, y0, x1 - x0, y1 - y0), in = b.cut(clips.isEmpty() ? all : clips.peekLast());
        if (in == null) return;
        if (from != to && !in.equals(b)) {
            int first = Mark.between(from, to, (in.y() - b.y()) / b.h()), end = Mark.between(from, to, (in.y() + in.h() - b.y()) / b.h());
            from = first;
            to = end;
        }
        add(new Mark.Fill(in, from, to, mix), in, depth(z), tested);
    }

    // ------------------------------------------------------------------ 文字

    /** {@link Pen} が書いた文字。 */
    void text(List<Pen.Run> runs, float x, float y, int color, boolean shadow, Matrix4f m) {
        drawn();
        for (Pen.Run r : runs) {
            var s = r.style();
            boolean line = s.isUnderlined() || s.isStrikethrough();
            if (r.text().isBlank() && !line) continue;
            float size = 9 * m.m11() * scale;
            Mark.Box b = new Mark.Box((m.m00() * (x + r.x()) + m.m30()) * scale, (m.m11() * y + m.m31()) * scale, r.width() * m.m00() * scale, size), in = window(b);
            if (in == null) continue;
            String how = (s.isBold() ? "§l" : "") + (s.isItalic() ? "§o" : "") + (s.isUnderlined() ? "§n" : "") + (s.isStrikethrough() ? "§m" : "") + (s.isObfuscated() ? "§k" : "");
            int c = tint(s.getColor() == null ? color : color & 0xFF000000 | s.getColor().getValue());
            add(new Mark.Text(b, how + r.text(), s.getFont().toString(), c, shadow ? r.shadow() * m.m11() * scale : 0, clip(in)), b, m.m32(), true);
        }
    }

    // ------------------------------------------------------------------ 絵

    private void image(Object what, int x, int y, int z, int w, int h, boolean whole, Stamps.Kind kind, Mark.Mix mix, float alpha, Consumer<GuiGraphics> draw) {
        if (w <= 0 || h <= 0) return;
        Mark.Box b = box(x, y, w, h), in = window(b);
        if (in == null) return;
        float[] c = RenderSystem.getShaderColor();
        float red = c[0], green = c[1], blue = c[2], light = alpha * c[3];
        if (kind == Stamps.Kind.SHADE) { // 色の濃さは、陰の濃さ
            light *= Math.max(red, Math.max(green, blue));
            red = green = blue = 1;
        }
        light = Math.round(Math.clamp(light, 0, 1) * 255) / 255f;
        if (light == 0) return;
        boolean small = whole && w * scale > WIDE && h * scale > WIDE;
        int tint = part(255, red) << 16 | part(255, green) << 8 | part(255, blue);
        Stamps.Stamp s = stamps.of(new Shown(what, small ? 0 : scale, tint), () -> new Stamps.Shot(small ? SMALL : w * scale, small ? SMALL : h * scale, new Mark.Box(0, 0, w, h), kind, g -> {
            g.setColor((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f, 1);
            draw.accept(g);
            g.setColor(1, 1, 1, 1);
        }));
        this.whole &= s.ready();
        add(new Mark.Image(b, s.src, light, mix, clip(in)), b, depth(z), ClientParts.depthTested());
    }

    @Override
    public void blitSprite(ResourceLocation at, int x, int y, int z, int w, int h) {
        image(new Sprite(at, w, h), x, y, z, w, h, false, Stamps.Kind.RAW, INVERTED.contains(at) ? Mark.Mix.INVERT : Mark.Mix.OVER, 1, g -> g.blitSprite(at, 0, 0, 0, w, h));
    }

    @Override
    public void blitSprite(ResourceLocation at, int tw, int th, int u, int v, int x, int y, int z, int w, int h) {
        image(new Cut(at, tw, th, u, v, w, h), x, y, z, w, h, false, Stamps.Kind.RAW, INVERTED.contains(at) ? Mark.Mix.INVERT : Mark.Mix.OVER, 1, g -> g.blitSprite(at, tw, th, u, v, 0, 0, 0, w, h));
    }

    @Override
    public void blit(ResourceLocation at, int x, int y, int z, float u, float v, int w, int h, int tw, int th) { sheet(at, x, y, z, w, h, u, v, w, h, tw, th); }

    @Override
    public void blit(ResourceLocation at, int x, int y, int w, int h, float u, float v, int uw, int vh, int tw, int th) { sheet(at, x, y, 0, w, h, u, v, uw, vh, tw, th); }

    private void sheet(ResourceLocation at, int x, int y, int z, int w, int h, float u, float v, int uw, int vh, int tw, int th) {
        boolean whole = u == 0 && v == 0 && uw == tw && vh == th;
        image(new Sheet(at, w, h, u, v, uw, vh, tw, th), x, y, z, w, h, whole, SHADES.contains(at) ? Stamps.Kind.SHADE : Stamps.Kind.RAW, Mark.Mix.OVER, 1, g -> g.blit(at, 0, 0, w, h, u, v, uw, vh, tw, th));
    }

    @Override
    public void blit(int x, int y, int z, int w, int h, TextureAtlasSprite s) {
        image(new Icon(s.atlasLocation(), s.contents().name(), w, h), x, y, z, w, h, true, Stamps.Kind.RAW, Mark.Mix.OVER, 1, g -> g.blit(0, 0, 0, w, h, s));
    }

    @Override
    public void blit(int x, int y, int z, int w, int h, TextureAtlasSprite s, float red, float green, float blue, float alpha) {
        float[] c = RenderSystem.getShaderColor().clone();
        RenderSystem.setShaderColor(c[0] * red, c[1] * green, c[2] * blue, c[3] * alpha);
        blit(x, y, z, w, h, s);
        RenderSystem.setShaderColor(c[0], c[1], c[2], c[3]);
    }

    // ------------------------------------------------------------------ アイテム

    @Override public void renderItem(ItemStack stack, int x, int y) { item(mc.player, stack, x, y, 0, 0); }

    @Override public void renderItem(ItemStack stack, int x, int y, int seed) { item(mc.player, stack, x, y, seed, 0); }

    @Override public void renderItem(ItemStack stack, int x, int y, int seed, int near) { item(mc.player, stack, x, y, seed, near); }

    @Override public void renderItem(LivingEntity who, ItemStack stack, int x, int y, int seed) { item(who, stack, x, y, seed, 0); }

    @Override public void renderFakeItem(ItemStack stack, int x, int y) { item(null, stack, x, y, 0, 0); }

    @Override public void renderFakeItem(ItemStack stack, int x, int y, int seed) { item(null, stack, x, y, seed, 0); }

    private void item(@Nullable LivingEntity who, ItemStack stack, int x, int y, int seed, int near) {
        if (stack.isEmpty()) return;
        BakedModel model = mc.getItemRenderer().getModel(stack, who == null ? mc.level : who.level(), who, seed);
        Look look = new Look(stack.getItem(), stack.isComponentsPatchEmpty() ? DataComponentPatch.EMPTY : stack.getComponentsPatch().forget(UNSEEN::contains), model);
        ItemStack one = stack.copyWithCount(1);
        last = look;
        lastStack = one;
        lastX = x;
        lastY = y;
        item(look, x, y, 150 + (model.isGui3d() ? near : 0), g -> {
            if (who == null) g.renderFakeItem(one, 0, 0, seed);
            else g.renderItem(who, one, 0, 0, seed);
        });
    }

    private void item(Object look, int x, int y, int z, Consumer<GuiGraphics> draw) {
        drawn();
        int side = 16 + EDGE * 2;
        Mark.Box b = box(x - EDGE, y - EDGE, side, side), in = window(b);
        if (in == null) return;
        Stamps.Stamp s = stamps.of(new Shown(look, scale, 0), () -> new Stamps.Shot(side * scale, side * scale, new Mark.Box(-EDGE, -EDGE, side, side), Stamps.Kind.MIXED, draw));
        whole &= s.ready();
        add(new Mark.Image(b, s.src, Math.clamp(RenderSystem.getShaderColor()[3], 0, 1), Mark.Mix.OVER, clip(in)), box(x, y, 16, 16), depth(z), true);
    }

    /** 直前のアイテムの、描かれた所だけに膜を重ねる（レシピ帳で選んだ、足りないアイテム）。 */
    private void veil(int x, int y, int color) {
        if (last == null || lastX != x || lastY != y) return;
        ItemStack one = lastStack;
        item(new Veiled(last, color), x, y, 150, g -> {
            g.renderFakeItem(one, 0, 0);
            g.fill(RenderType.guiGhostRecipeOverlay(), 0, 0, 16, 16, color);
        });
    }

    // ------------------------------------------------------------------ 切り抜きと、まとめて描く合図

    @Override
    public void enableScissor(int x0, int y0, int x1, int y1) {
        Mark.Box b = new Mark.Box(x0 * scale, y0 * scale, Math.max(0, x1 - x0) * scale, Math.max(0, y1 - y0) * scale), in = b.cut(clips.isEmpty() ? all : clips.peekLast());
        clips.addLast(in == null ? new Mark.Box(x0 * scale, y0 * scale, 0, 0) : in);
    }

    @Override public void disableScissor() { clips.removeLast(); }

    @Override
    public boolean containsPointInScissor(int x, int y) {
        Mark.Box in = clips.peekLast();
        return in == null || x * scale >= in.x() && x * scale < in.x() + in.w() && y * scale >= in.y() && y * scale < in.y() + in.h();
    }

    /** 名指しで受けなかった物を、姿 1 つにする。 */
    @Override
    public void flush() {
        Strokes.Figure f = strokes.take();
        if (f == null) return;
        drawn();
        Mark.Box cover = new Mark.Box((float) Math.floor(f.box.x() * scale), (float) Math.floor(f.box.y() * scale), 0, 0);
        cover = new Mark.Box(cover.x(), cover.y(), (float) Math.ceil((f.box.x() + f.box.w()) * scale) - cover.x(), (float) Math.ceil((f.box.y() + f.box.h()) * scale) - cover.y());
        Mark.Box b = cover.cut(clips.isEmpty() ? all : clips.peekLast());
        if (b == null) {
            f.close();
            return;
        }
        Mark.Box frame = new Mark.Box(b.x() / scale, b.y() / scale, b.w() / scale, b.h() / scale);
        Stamps.Seen seen = stamps.figure(figures++, new Shape(f.mark, b, scale), b, () -> new Stamps.Shot((int) b.w(), (int) b.h(), frame, Stamps.Kind.MIXED, g -> f.draw()), f::close);
        if (seen == null) whole = false;
        else add(new Mark.Image(seen.box(), seen.stamp().src, Math.clamp(RenderSystem.getShaderColor()[3], 0, 1), Mark.Mix.OVER, null), seen.box(), f.z, true);
    }
}
