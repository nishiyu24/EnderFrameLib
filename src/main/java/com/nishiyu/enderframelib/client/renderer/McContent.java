package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.EntitySpecs;
import com.nishiyu.enderframelib.client.ItemSpecs;
import com.nishiyu.enderframelib.client.McHostFont;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.WebSceneContext;
import com.nishiyu.enderframelib.dom.McHostElements;
import io.github.bulixengine.extension.ElementRenderer;
import io.github.bulixengine.extension.ExtensionContext;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Minecraft だけが描ける中身を、エンジンの公開の拡張の口で渡す（M6f-7F。以前は {@code MinecraftHostTextures} がエンジンの内部の口
 * {@code HostTextures} で、描く前にフレームの中身を集めて描き置いた）。
 *
 * <ul>
 *   <li>{@code <mc-scene>}・{@code <mc-entity>}: 要素のレンダラー（{@code ElementRenderer}）。Minecraft の文脈でテクスチャへ描き、描き終わりの
 *       同期を添えて返す（{@link McDrawing}）。動くもの（回る場面・待機の動き）は {@code LiveHostContent} がビューに描き直させる。</li>
 *   <li>{@code item:}・{@code player:}・{@code effect:}・{@code fluid:} の画像: 画像の口（{@link McPictures}）。</li>
 *   <li>Minecraft の書体の文字: 書体の口（{@link McHostFont}）。</li>
 * </ul>
 *
 * <p>セッションのビューはセッションの番号を持つ拡張（場面はセッションの {@link WebSceneContext} から引く）。ほかのビュー（追跡表示の板）は
 * 場面を持たない。全て描画スレッドで描く。</p>
 */
public final class McContent implements McHostElements.ClientContent {
    private final String sessionId;
    /** 指定 → サンプルのエンティティ。{@link #previewLevel} のもの（ワールドが替わったら空にする。実体は前のワールドを丸ごと持ち続ける）。 */
    private final Map<String, Entity> previewEntities = new HashMap<>();
    private net.minecraft.world.level.Level previewLevel;

    /** ページ（この {@link McContent}）ごと。セッションの ID で引くと、開き直したページに、閉じたページの絵が出る。 */
    private record SceneKey(McContent owner, String scene, boolean still) {}

    private record EntityKey(McContent owner, long element, boolean still) {}

    private final McPictures.Page pictures = McPictures.page();

    /** @param sessionId 場面を引くセッション（null なら場面を描かない） */
    public McContent(String sessionId) {
        this.sessionId = sessionId;
    }

    @Override
    public void install(ExtensionContext ctx) {
        ctx.resources().fonts(McHostFont::of);
        ctx.resources().register("item", pictures::item);
        ctx.resources().register("player", pictures::drawn);
        ctx.resources().register("effect", pictures::sprite);
        ctx.resources().register("fluid", pictures::sprite);
    }

    @Override
    public ElementRenderer scene() {
        return slot -> {
            if (sessionId == null) return null;
            String key = slot.id().isEmpty() ? "~" + slot.element() : slot.id();
            WebSceneContext scene = WebSceneContext.getOrCreate(sessionId, key);
            if (scene == null) return null;
            float w = slot.contentWidth(), h = slot.contentHeight();
            return McDrawing.draw(sceneKey(key), slot.version(), w, h, slot.pixelWidth(), slot.pixelHeight(), false,
                    g -> SceneDrawing.draw(scene.shown(slot.attributes(), w, h, McDrawing.now()), g.pose(), g.bufferSource(), w, h));
        };
    }

    /** 場面 {@code scene} の絵を覚えておく鍵。止めて撮る絵は、画面で回っている絵と分ける。 */
    Object sceneKey(String scene) { return new SceneKey(this, scene, McDrawing.isStill()); }

    @Override
    public ElementRenderer entity() {
        return slot -> {
            String spec = EntitySpecs.of(slot.attributes()::get);
            SessionContext session = sessionId != null ? ClientWebManager.getSession(sessionId) : null;
            EntityPose pose = session != null ? session.stateStore().entityPose(slot.id()) : EntityPose.TURNING;
            float w = slot.contentWidth(), h = slot.contentHeight();
            return McDrawing.draw(new EntityKey(this, slot.element(), McDrawing.isStill()), slot.version(), w, h, slot.pixelWidth(), slot.pixelHeight(), false,
                    g -> drawEntity(g, spec, pose, w, h));
        };
    }

    /**
     * 要素 {@code tag}（属性は {@code attributes}）の、Minecraft だけが描ける中身を描けないなら、その理由（描ける・そういう中身が無いなら null）。
     * ページを作る人には、何も出ないことしか見えない。Minecraft のスレッドで。
     */
    public static @Nullable String undrawn(String tag, Map<String, String> attributes) {
        if (tag.equals("mc-entity")) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.level == null) return "entities are drawn only in a world";
            String spec = EntitySpecs.of(attributes::get);
            ResourceLocation id = ResourceLocation.tryParse(spec);
            return EntitySpecs.isSelf(spec) || id != null && BuiltInRegistries.ENTITY_TYPE.containsKey(id) ? null : "there is no entity " + spec;
        }
        String src = attributes.getOrDefault("src", "").trim();
        if (!tag.equals("img") || !src.startsWith("item:")) return null;
        return ItemSpecs.missing(src.substring(5));
    }

    /** 箱の中に立たせる（{@link EntityStand}）。 */
    private void drawEntity(GuiGraphics g, String spec, EntityPose pose, float w, float h) {
        Entity entity = previewEntity(spec);
        if (entity == null) return;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.mulPose(EntityStand.matrix(pose, w, h, entity.getBbHeight(), McDrawing.now()));
        Lighting.setupForEntityInInventory();
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        dispatcher.setRenderShadow(false);
        try {
            if (entity instanceof LivingEntity le) {
                float body = le.yBodyRot, head = le.yHeadRot, yRot = le.getYRot(), xRot = le.getXRot();
                le.yBodyRot = 0f;
                le.yHeadRot = 0f;
                le.setYRot(0f);
                le.setXRot(0f);
                try {
                    RenderSystem.runAsFancy(() -> dispatcher.render(le, 0, 0, 0, 0f, 1f, ps, g.bufferSource(), 0xF000F0));
                } finally {
                    le.yBodyRot = body;
                    le.yHeadRot = head;
                    le.setYRot(yRot);
                    le.setXRot(xRot);
                }
            } else {
                RenderSystem.runAsFancy(() -> dispatcher.render(entity, 0, 0, 0, 0f, 1f, ps, g.bufferSource(), 0xF000F0));
            }
            g.flush();
        } catch (RuntimeException ignored) {
            // 描けないエンティティ（描画器の無い型など）は何も描かない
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
        if (EntitySpecs.isSelf(spec)) return mc.player;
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
}
