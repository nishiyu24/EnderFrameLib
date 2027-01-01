package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.ClientFrameClock;
import com.nishiyu.enderframelib.resource.ItemChoices;
import com.nishiyu.enderframelib.client.ItemSpecs;
import com.nishiyu.enderframelib.client.media.ImageMemory;
import com.nishiyu.enderframelib.loader.client.Drawing;
import io.github.bulixengine.extension.SurfaceImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * {@code item:}・{@code player:}・{@code effect:}・{@code fluid:} の画像。全てのビューが 1 組を分け合い、合計のバイトで抑える（EF3-7）。
 *
 * <p>アイテムと頭は Minecraft が描いた画素を読み戻す。読み戻すと GPU が描き終えるまで止まるので、論理の側が先に聞いた名前（{@link Page}）をまとめて
 * 1 枚に描き、1 度で読む。以前は 1 つずつ描いて読み、54 個を初めて出すページで 45 ms 前後止まった。</p>
 *
 * <p>Minecraft の登録簿・アトラス・皮膚は描画スレッドでだけ引く。ほかのスレッドには、覚えた画素か透明の仮の画素を答える。</p>
 */
final class McPictures {
    /** 強く持つ量（アイテムの絵なら 1024 個）。溢れても、ページが使っている間は {@link ImageMemory} が弱い参照で覚えている。 */
    private static final long LIMIT = 16L << 20;
    /** 1 枚にまとめる数。 */
    static final int SHEET = 128;
    /** 候補の順に替わる絵で、先に描いておく候補の数。 */
    private static final int AHEAD = 32;
    /** ページ 1 つが、描く前に控える名前の数（名前はサーバーのページが決める）。 */
    private static final int MAX_WANTED = 4096;
    /** 絵の画素（CSS px の 4 倍）。 */
    private static final int SCALE = 4;
    /** アイテム・頭・効果のアイコンの固有の大きさ（CSS px）。 */
    private static final float ITEM_CSS = 16f, PLAYER_CSS = 8f, EFFECT_CSS = 18f;

    private static final McPictures SHARED = new McPictures(new GamePainter());

    /** 描く絵 1 つ: 1 辺の画素、1 辺の CSS px、中身。 */
    record Picture(int side, float css, Consumer<GuiGraphics> body) {}

    /** Minecraft の描画の口（試験は偽物を渡す）。 */
    interface Painter {
        boolean onRenderThread();

        /** {@link McDrawing#sheet(List)}。 */
        List<int[]> sheet(List<Picture> pictures);

        /** 今描いている面の時刻（ミリ秒）。描いていなければ、今の時刻。 */
        double now();

        /** 今の資源の個体（資源パックを読み直すと替わる）。 */
        Object resources();

        ResourceLocation skin(String player);
    }

    private static final class GamePainter implements Painter {
        @Override public boolean onRenderThread() { return McDrawing.onRenderThread(); }

        @Override public List<int[]> sheet(List<Picture> pictures) { return McDrawing.sheet(pictures); }

        @Override public double now() { return McDrawing.onRenderThread() ? McDrawing.now() : ClientFrameClock.now(); }

        @Override public Object resources() { return Minecraft.getInstance().getModelManager().getMissingModel(); } // 読み直すたびに全ての模型を作り直す

        @Override public ResourceLocation skin(String player) { return playerSkin(player); }
    }

    private final Painter painter;
    private final ImageMemory memory;
    private final ItemChoices.Memory choices = new ItemChoices.Memory();
    /** 覚えた絵を描いたときの資源（描画スレッドだけが触る）。 */
    private @Nullable Object resources;

    private McPictures(Painter painter) {
        this(painter, LIMIT);
    }

    McPictures(Painter painter, long limit) {
        this.painter = painter;
        this.memory = new ImageMemory(limit);
    }

    /** 新しいビューの画像の口。 */
    static Page page() {
        return SHARED.open();
    }

    Page open() {
        return new Page();
    }

    /** 資源パックを読み直した。ページが画像を聞き直す前に呼ぶ（聞かれた名前を、またまとめて描けるように）。 */
    static void forget() {
        SHARED.clear();
    }

    void clear() {
        memory.clear();
    }

    /** 覚えている絵。資源が替わっていれば、全て忘れる（描画スレッド）。 */
    private @Nullable SurfaceImage current(String key) {
        Object now = painter.resources();
        if (now != resources) memory.clear();
        resources = now;
        return known(key);
    }

    private @Nullable SurfaceImage known(@Nullable String key) {
        return key != null && memory.get(key) instanceof SurfaceImage image ? image : null;
    }

    private void draw(Map<String, Picture> pictures) {
        List<int[]> pixels;
        try {
            pixels = painter.sheet(List.copyOf(pictures.values()));
        } catch (RuntimeException e) {
            if (pictures.size() > 1) { // どれかが描けない（ほかの MOD の描画器が投げた）: 1 つずつにして、描けるものは出す
                pictures.forEach((key, picture) -> draw(Map.of(key, picture)));
                return;
            }
            String key = pictures.keySet().iterator().next();
            EnderFrameLib.LOGGER.warn("Drawing the picture '{}' failed", key, e);
            memory.arrived(key, null);
            return;
        }
        int i = 0;
        for (var e : pictures.entrySet()) {
            Picture p = e.getValue();
            memory.arrived(e.getKey(), new SurfaceImage(p.side(), p.side(), pixels.get(i++), p.css(), p.css()));
        }
    }

    /** ビュー 1 つの画像の口。 */
    final class Page {
        /** 論理の側が聞いて、まだ絵が無い名前（文書の順）。 */
        private final Set<String> wanted = new LinkedHashSet<>();
        /** {@code player:…} → 最後に描いた皮膚の絵の名前（名前はサーバーのページが決めるので、数を抑える）。 */
        private final Map<String, String> faces = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 256; }
        });

        /**
         * {@code item:<アイテム>} の絵。候補が 2 つ以上あれば、今描いている時刻のもの（{@link ItemChoices}。EF14-1）。続きの候補も一緒に描いておき、
         * 替わるたびに読み戻して止まらないようにする。
         */
        @Nullable SurfaceImage item(String src) {
            long turn = ItemChoices.turn(painter.now());
            List<String> items = choices.of(src.substring(5), turn);
            if (items.isEmpty()) return null;
            int at = Math.floorMod(turn, items.size());
            String shown = "item:" + items.get(at);
            if (known(shown) == null) {
                for (int i = 1; i < Math.min(AHEAD, items.size()); i++) {
                    String next = "item:" + items.get((at + i) % items.size());
                    if (known(next) == null && !memory.failed(next)) want(next);
                }
            }
            return drawn(shown);
        }

        /** 1 つのアイテム（{@code item:}。{@link com.nishiyu.enderframelib.api.ItemText} の形）と {@code player:<名前|UUID|@self>}。資源パックを読み直すか皮膚が届くと、別の絵になる。 */
        @Nullable SurfaceImage drawn(String src) {
            boolean player = src.startsWith("player:");
            float css = player ? PLAYER_CSS : ITEM_CSS;
            if (!painter.onRenderThread()) {
                String key = player ? faces.get(src) : src;
                SurfaceImage known = known(key);
                if (known != null) return known;
                if (key != null && memory.failed(key)) return null;
                want(src);
                return placeholder(css);
            }
            String key = key(src);
            SurfaceImage known = current(key);
            if (known != null || memory.failed(key)) return known;
            Map<String, Picture> sheet = new LinkedHashMap<>();
            for (String name : next(src)) {
                String k = key(name);
                if (known(k) == null && !memory.failed(k)) sheet.put(k, picture(name, k));
            }
            draw(sheet);
            return known(key);
        }

        /** 絵を覚える名前。頭は皮膚ごと（描画スレッド）。 */
        private String key(String src) {
            if (!src.startsWith("player:")) return src;
            String key = "player:" + painter.skin(src.substring(7).trim());
            faces.put(src, key);
            return key;
        }

        private Picture picture(String src, String key) {
            if (src.startsWith("item:")) return new Picture(Math.round(ITEM_CSS * SCALE), ITEM_CSS, g -> drawItem(g, src.substring(5).trim()));
            ResourceLocation skin = ResourceLocation.parse(key.substring(7));
            return new Picture(Math.round(PLAYER_CSS * SCALE), PLAYER_CSS, g -> PlayerFaceRenderer.draw(g, skin, 0, 0, 8));
        }

        private void want(String src) {
            synchronized (wanted) {
                if (wanted.size() >= MAX_WANTED && !wanted.contains(src)) wanted.remove(wanted.iterator().next());
                wanted.add(src);
            }
        }

        /** {@code first} と一緒に描く名前。文書でその後に続くものから（見えている所の続き）。 */
        private List<String> next(String first) {
            synchronized (wanted) {
                List<String> order = new ArrayList<>(wanted);
                int at = order.indexOf(first);
                if (at < 0) order.addFirst(first);
                else Collections.rotate(order, -at);
                List<String> out = List.copyOf(order.subList(0, Math.min(SHEET, order.size())));
                out.forEach(wanted::remove);
                return out;
            }
        }

        /**
         * {@code effect:<id>}（状態効果のアイコン）と {@code fluid:<id>}（流体の静止テクスチャに流体の色を掛けたもの。敷き詰めは CSS の
         * {@code background-repeat}）。どちらもスプライトの 1 枚目で、Minecraft が持つ画素から作る。無いものは画像が無い。
         */
        @Nullable SurfaceImage sprite(String src) {
            boolean effect = src.startsWith("effect:");
            float css = effect ? EFFECT_CSS : ITEM_CSS;
            SurfaceImage known = painter.onRenderThread() ? current(src) : known(src);
            if (known != null || memory.failed(src)) return known;
            if (!painter.onRenderThread()) return placeholder(css);
            Sprite found = null;
            try {
                ResourceLocation id = ResourceLocation.parse(src.substring(src.indexOf(':') + 1).trim());
                found = effect ? effectSprite(id) : fluidSprite(id);
            } catch (RuntimeException e) {
                // 名前として読めない・資源が無い
            }
            memory.arrived(src, found == null ? null : found.image(css));
            return known(src);
        }
    }

    private static final Map<Float, SurfaceImage> PLACEHOLDERS = Map.of(
            ITEM_CSS, transparent(ITEM_CSS), PLAYER_CSS, transparent(PLAYER_CSS), EFFECT_CSS, transparent(EFFECT_CSS));

    private static SurfaceImage transparent(float css) {
        return new SurfaceImage(1, 1, new int[1], css, css);
    }

    /** 透明の仮の画素（固有の大きさだけを答える）。 */
    private static SurfaceImage placeholder(float css) {
        return PLACEHOLDERS.get(css);
    }

    /** スプライトと掛ける色（0 なら掛けない）。 */
    private record Sprite(TextureAtlasSprite sprite, int tint) {
        SurfaceImage image(float css) {
            var contents = sprite.contents();
            SpritePixels px = SpritePixels.firstFrame(contents.getOriginalImage(), contents.width(), contents.height(), tint);
            return new SurfaceImage(px.width(), px.height(), px.argb(), css, css);
        }
    }

    private static @Nullable Sprite effectSprite(ResourceLocation id) {
        return BuiltInRegistries.MOB_EFFECT.getHolder(id).map(e -> new Sprite(Minecraft.getInstance().getMobEffectTextures().get(e), 0)).orElse(null);
    }

    private static @Nullable Sprite fluidSprite(ResourceLocation id) {
        var fluid = BuiltInRegistries.FLUID.get(id);
        if (fluid == net.minecraft.world.level.material.Fluids.EMPTY) return null;
        Drawing.FluidLook look = Drawing.fluid(fluid);
        return look == null ? null : new Sprite(
                Minecraft.getInstance().getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(look.still()), look.tint());
    }

    /** アイテムをインベントリと同じ見た目で描く（{@link ItemSpecs#item}。無いアイテムは何も描かない）。 */
    private static void drawItem(GuiGraphics g, String spec) {
        ItemStack stack = ItemSpecs.item(spec);
        if (stack.isEmpty()) return;
        g.renderFakeItem(stack, 0, 0);
        g.renderItemDecorations(Minecraft.getInstance().font, stack, 0, 0);
    }

    /** {@code @self}・名前・UUID のプレイヤーの皮膚。接続中のプレイヤーに無ければ皮膚の取得を頼む（届くまでは既定の皮膚）。 */
    static ResourceLocation playerSkin(String target) {
        Minecraft mc = Minecraft.getInstance();
        if ((target == null || target.isEmpty() || "@self".equalsIgnoreCase(target)) && mc.player != null) {
            return mc.player.getSkin().texture();
        }
        if (mc.getConnection() != null) {
            for (net.minecraft.client.multiplayer.PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                if (info.getProfile().getName().equalsIgnoreCase(target) || info.getProfile().getId().toString().equalsIgnoreCase(target)) {
                    return info.getSkin().texture();
                }
            }
        }
        java.util.UUID uuid;
        try {
            uuid = java.util.UUID.fromString(target);
        } catch (IllegalArgumentException e) {
            uuid = java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:" + target).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return mc.getSkinManager().getInsecureSkin(new com.mojang.authlib.GameProfile(uuid, target)).texture();
    }
}
