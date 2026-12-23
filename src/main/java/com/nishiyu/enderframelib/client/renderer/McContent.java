package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nishiyu.enderframelib.client.McHostFont;
import com.nishiyu.enderframelib.client.WebSceneContext;
import com.nishiyu.enderframelib.content.McHostElements;
import io.github.bulixengine.extension.ElementRenderer;
import io.github.bulixengine.extension.ExtensionContext;
import io.github.bulixengine.extension.HostDrawSlot;
import io.github.bulixengine.extension.HostDrawing;
import io.github.bulixengine.extension.SurfaceImage;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Minecraft だけが描ける中身を、エンジンの公開の拡張の口で渡す（M6f-7F。以前は {@code MinecraftHostTextures} がエンジンの内部の口
 * {@code HostTextures} で、描く前にフレームの中身を集めて描き置いた）。
 *
 * <ul>
 *   <li>{@code <mc-scene>}・{@code <mc-entity>}: 要素の描き手（{@code ElementRenderer}）。Minecraft の文脈でテクスチャへ描き、描き終わりの
 *       同期を添えて返す（{@link McDrawing}）。動くもの（回る場面・待機の動き）は {@code LiveHostContent} がビューに描き直させる。</li>
 *   <li>{@code item:}・{@code player:} の画像: 画像の口（{@code ImageSource}）。描画スレッドで読み戻した画素を覚えて同じ配列で返す（エンジンは
 *       同じ配列を変換し直さない）。描画スレッドの外（論理の側の採寸）は覚えた画素か、まだなら透明の仮の画素。</li>
 *   <li>{@code effect:}・{@code fluid:} の画像: 同じ口で、状態効果のアイコンと流体の静止テクスチャ（色を掛けた 1 枚目）を描画スレッドで画素に
 *       する（M6f-7G。以前はエンジンの内部の画像の読み方 {@code MinecraftMediaBridge} が描く項目ごとに引き、角丸の無い流体は箱の大きさで敷き
 *       詰めた。敷き詰めは CSS の {@code background-repeat} で書く）。</li>
 *   <li>Minecraft の書体の文字: 書体の口（{@link McHostFont}）。</li>
 * </ul>
 *
 * <p>セッションのビューはセッションの番号を持つ拡張（場面はセッションの {@link WebSceneContext} から引く）。ほかのビュー（追跡表示の板）は
 * 場面を持たない。全て描画スレッドで描く。</p>
 */
public final class McContent implements McHostElements.ClientContent {
    /** 画像の口の画素（CSS px の 4 倍）。 */
    private static final int IMAGE_SCALE = 4;
    /** 覚える画像の数の上限。 */
    private static final int MAX_IMAGES = 256;
    /** 品物・頭の固有の大きさ（CSS px）。 */
    private static final float ITEM_CSS = 16f, PLAYER_CSS = 8f;
    /** 状態効果のアイコンの固有の大きさ（CSS px。Minecraft の効果のスプライトの大きさ）。 */
    private static final float EFFECT_CSS = 18f;

    private final String sessionId;
    /** {@code src} → 読み戻した画素（描画スレッドだけが書く）。 */
    private final Map<String, Cached> images = java.util.Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Cached> e) { return size() > MAX_IMAGES; }
    });
    /** 指定 → 見本の実体。{@link #previewLevel} のもの（ワールドが替わったら空にする。実体は前のワールドを丸ごと持ち続ける）。 */
    private final Map<String, Entity> previewEntities = new HashMap<>();
    private net.minecraft.world.level.Level previewLevel;

    private record Cached(Object stamp, SurfaceImage image) {}

    private record SceneKey(String sessionId, String scene) {}

    private record EntityKey(McContent owner, long element) {}

    /** 画像の中身を画素にする口（Minecraft の描画。試験は偽物を渡す）。 */
    interface Painter {
        boolean onRenderThread();

        /** {@link McDrawing#pixels(float, float, int, int, java.util.function.Consumer)}。 */
        int[] pixels(float w, float h, int pw, int ph, java.util.function.Consumer<GuiGraphics> body);

        /** 今の資源の個体（資源パックを読み直すと替わる。描画スレッドで読む）。 */
        Object resources();
    }

    private static final class GamePainter implements Painter {
        @Override
        public boolean onRenderThread() {
            return McDrawing.onRenderThread();
        }

        @Override
        public int[] pixels(float w, float h, int pw, int ph, java.util.function.Consumer<GuiGraphics> body) {
            return McDrawing.pixels(w, h, pw, ph, body);
        }

        @Override
        public Object resources() {
            return Minecraft.getInstance().getModelManager().getMissingModel(); // 読み直すたびに全ての模型を作り直す
        }
    }

    private final Painter painter;

    /** @param sessionId 場面を引くセッション（null なら場面を描かない） */
    public McContent(String sessionId) {
        this(sessionId, new GamePainter());
    }

    McContent(String sessionId, Painter painter) {
        this.sessionId = sessionId;
        this.painter = painter;
    }

    @Override
    public void install(ExtensionContext ctx) {
        ctx.resources().fonts(McHostFont::of);
        ctx.resources().register("item", this::item);
        ctx.resources().register("player", this::player);
        ctx.resources().register("effect", this::effect);
        ctx.resources().register("fluid", this::fluid);
    }

    @Override
    public ElementRenderer scene() {
        return slot -> {
            if (sessionId == null) return null;
            String key = slot.id().isEmpty() ? "~" + slot.element() : slot.id();
            WebSceneContext scene = WebSceneContext.getOrCreate(sessionId, key);
            if (scene == null) return null;
            float w = slot.contentWidth(), h = slot.contentHeight();
            return McDrawing.draw(new SceneKey(sessionId, key), slot.version(), w, h, slot.pixelWidth(), slot.pixelHeight(), false,
                    g -> scene.render(slot.attributes(), g.pose(), g.bufferSource(), w, h));
        };
    }

    @Override
    public ElementRenderer entity() {
        return slot -> {
            String spec = entitySpec(slot.attributes());
            float w = slot.contentWidth(), h = slot.contentHeight();
            return McDrawing.draw(new EntityKey(this, slot.element()), slot.version(), w, h, slot.pixelWidth(), slot.pixelHeight(), false,
                    g -> drawEntity(g, spec, w, h));
        };
    }

    /** {@code <mc-entity entity="…">}（無ければ {@code src}、どちらも無ければ自分）の実体の指定。{@code entity:} の接頭辞は外す。 */
    static String entitySpec(Map<String, String> attributes) {
        String spec = attributes.getOrDefault("entity", attributes.getOrDefault("src", "")).trim();
        if (spec.startsWith("entity:")) spec = spec.substring(7).trim();
        return spec.isEmpty() ? "@self" : spec;
    }

    /** {@code item:<id>[*<個数>]}。資源パックを読み直したら描き直す（EF2-12）。 */
    SurfaceImage item(String src) {
        return image(src, painter.onRenderThread() ? painter.resources() : null, ITEM_CSS, g -> drawItem(g, src.substring(5).trim(), ITEM_CSS, ITEM_CSS));
    }

    /** {@code player:<名前|UUID|@self>}。皮膚が届いたら描き直す（皮膚の場所が変わる）。 */
    private SurfaceImage player(String src) {
        String target = src.substring(7).trim();
        if (!painter.onRenderThread()) return image(src, null, PLAYER_CSS, null);
        ResourceLocation skin = playerSkin(target);
        return image(src, skin, PLAYER_CSS, g -> drawPlayer(g, skin, PLAYER_CSS, PLAYER_CSS));
    }

    /**
     * {@code src} の画素。描画スレッドで、覚えた画素が無いか印 {@code stamp} が違えば描いて読み戻す。ほかのスレッドは覚えた画素か仮の画素
     * （{@code stamp} が null なら印を見ない）。
     */
    private SurfaceImage image(String src, Object stamp, float css, java.util.function.Consumer<GuiGraphics> body) {
        Cached c = images.get(src);
        if (!painter.onRenderThread() || body == null) return c != null ? c.image() : placeholder(css);
        if (c != null && java.util.Objects.equals(c.stamp(), stamp)) return c.image();
        int px = Math.round(css * IMAGE_SCALE);
        int[] argb = painter.pixels(css, css, px, px, body);
        if (argb == null) return c != null ? c.image() : placeholder(css);
        SurfaceImage img = new SurfaceImage(px, px, argb, css, css);
        images.put(src, new Cached(stamp, img));
        return img;
    }

    private static final SurfaceImage PLACEHOLDER_ITEM = new SurfaceImage(1, 1, new int[1], ITEM_CSS, ITEM_CSS);
    private static final SurfaceImage PLACEHOLDER_PLAYER = new SurfaceImage(1, 1, new int[1], PLAYER_CSS, PLAYER_CSS);
    private static final SurfaceImage PLACEHOLDER_EFFECT = new SurfaceImage(1, 1, new int[1], EFFECT_CSS, EFFECT_CSS);

    private static SurfaceImage placeholder(float css) {
        return css == ITEM_CSS ? PLACEHOLDER_ITEM : css == EFFECT_CSS ? PLACEHOLDER_EFFECT : PLACEHOLDER_PLAYER;
    }

    /** {@code effect:<id>}: 状態効果のアイコン（スプライトの 1 枚目）。無い効果は画像が無い。 */
    private SurfaceImage effect(String src) {
        return sprite(src, EFFECT_CSS, () -> {
            var holder = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.parse(src.substring(7).trim()));
            return holder.isEmpty() ? null : new Sprite(Minecraft.getInstance().getMobEffectTextures().get(holder.get()), 0);
        });
    }

    /**
     * {@code fluid:<id>}: 流体の静止テクスチャの 1 枚目に流体の色を掛けたもの（固有の大きさは 16 CSS px。敷き詰めは CSS の
     * {@code background-repeat}）。無い流体は画像が無い。
     */
    private SurfaceImage fluid(String src) {
        return sprite(src, ITEM_CSS, () -> {
            var fluid = BuiltInRegistries.FLUID.get(ResourceLocation.parse(src.substring(6).trim()));
            if (fluid == net.minecraft.world.level.material.Fluids.EMPTY) return null;
            var ext = net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions.of(fluid);
            ResourceLocation still = ext.getStillTexture();
            return still == null ? null : new Sprite(
                    Minecraft.getInstance().getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(still), ext.getTintColor());
        });
    }

    /**
     * スプライトの画像 {@code src}（固有の大きさ {@code css}）。描画スレッドでスプライトを引き（{@code find}。無ければ null）、覚えたスプライトと
     * 同じなら覚えた画素を返し、違えば（資源パックの再読込でスプライトが替わった）1 枚目に色を掛けた画素にして覚え直す（無ければ「無い」を
     * 覚える）。ほかのスレッドは覚えた画素か仮の画素（Minecraft の登録簿とアトラスは描画スレッドでだけ引く）。
     */
    private SurfaceImage sprite(String src, float css, java.util.function.Supplier<Sprite> find) {
        Cached c = images.get(src);
        if (!painter.onRenderThread()) return c != null ? c.image() : placeholder(css);
        Sprite found;
        try {
            found = find.get();
        } catch (RuntimeException e) {
            found = null; // 名前として読めない・資源が無い
        }
        Object stamp = found == null ? null : found.sprite();
        if (c != null && c.stamp() == stamp) return c.image();
        SurfaceImage img = null;
        if (found != null) {
            var contents = found.sprite().contents();
            SpritePixels px = SpritePixels.firstFrame(contents.getOriginalImage(), contents.width(), contents.height(), found.tint());
            img = new SurfaceImage(px.width(), px.height(), px.argb(), css, css);
        }
        images.put(src, new Cached(stamp, img));
        return img;
    }

    /** 引いたスプライトと掛ける色（0 なら掛けない）。覚えの印はスプライトの個体（資源パックの再読込で替わる）。 */
    private record Sprite(net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, int tint) {}

    /** GUI の品物の描き方（インベントリと同じ見た目）を箱の大きさへ拡げる。 */
    private static void drawItem(GuiGraphics g, String spec, float w, float h) {
        int count = 1;
        int star = spec.indexOf('*');
        if (star >= 0) {
            try {
                count = Math.max(1, Integer.parseInt(spec.substring(star + 1).trim()));
            } catch (NumberFormatException ignored) {
            }
            spec = spec.substring(0, star).trim();
        }
        ResourceLocation id = ResourceLocation.tryParse(spec);
        if (id == null) return;
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR) return;
        ItemStack stack = new ItemStack(item, count);
        g.pose().pushPose();
        g.pose().scale(w / 16f, h / 16f, 1f);
        g.renderFakeItem(stack, 0, 0);
        g.renderItemDecorations(Minecraft.getInstance().font, stack, 0, 0);
        g.pose().popPose();
    }

    /** 足元を箱の下寄りに置き、ゆっくり回す。 */
    private void drawEntity(GuiGraphics g, String spec, float w, float h) {
        Entity entity = previewEntity(spec);
        if (entity == null) return;
        float bbH = Math.max(0.8f, entity.getBbHeight());
        float scale = Math.min(w, h) * 0.72f / bbH;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(w * 0.5f, h * 0.88f, 100f);
        ps.scale(scale, -scale, scale);
        ps.mulPose(Axis.XP.rotationDegrees(-15f));
        ps.mulPose(Axis.YP.rotationDegrees((Util.getMillis() % 12000L) / 12000f * 360f));
        Lighting.setupForEntityInInventory();
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        dispatcher.setRenderShadow(false);
        try {
            if (entity instanceof LivingEntity le) {
                float body = le.yBodyRot, head = le.yHeadRot, yRot = le.getYRot();
                le.yBodyRot = 180f;
                le.yHeadRot = 180f;
                le.setYRot(180f);
                try {
                    RenderSystem.runAsFancy(() -> dispatcher.render(le, 0, 0, 0, 0f, 1f, ps, g.bufferSource(), 0xF000F0));
                } finally {
                    le.yBodyRot = body;
                    le.yHeadRot = head;
                    le.setYRot(yRot);
                }
            } else {
                RenderSystem.runAsFancy(() -> dispatcher.render(entity, 0, 0, 0, 0f, 1f, ps, g.bufferSource(), 0xF000F0));
            }
            g.flush();
        } catch (RuntimeException ignored) {
            // 描けない実体（描画器の無い型など）は何も描かない
        } finally {
            dispatcher.setRenderShadow(true);
            ps.popPose();
            Lighting.setupFor3DItems();
        }
    }

    private Entity previewEntity(String spec) {
        Minecraft mc = Minecraft.getInstance();
        if (previewLevel != mc.level) {
            previewEntities.clear();
            previewLevel = mc.level;
        }
        if (mc.level == null) return null;
        if (spec.isEmpty() || "@self".equalsIgnoreCase(spec)) return mc.player;
        Entity cached = previewEntities.get(spec);
        if (cached != null) return cached;
        Entity created = null;
        ResourceLocation id = ResourceLocation.tryParse(spec);
        if (id != null && BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
            created = BuiltInRegistries.ENTITY_TYPE.get(id).create(mc.level);
        }
        if (created != null) previewEntities.put(spec, created);
        return created;
    }

    /** 顔と帽子の 2 層を箱いっぱいに描く。 */
    private static void drawPlayer(GuiGraphics g, ResourceLocation skin, float w, float h) {
        g.pose().pushPose();
        g.pose().scale(w / 8f, h / 8f, 1f);
        PlayerFaceRenderer.draw(g, skin, 0, 0, 8);
        g.pose().popPose();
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
