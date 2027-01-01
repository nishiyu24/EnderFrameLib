package com.nishiyu.enderframelib.client.renderer;


import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nishiyu.enderframelib.ModCode;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.surface.ItemSurfacePlacement;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * 手持ちアイテム（タブレットやポータブルスクリーン等）の表面にWeb画面を描画するための汎用ヘルパー
 */
public class WebItemRendererHelper {

    /**
     * 一人称視点で下を向いた際の見やすさ補正と両手持ち時のZオフセットを適用する
     */
    public static void applyFirstPersonHandShift(ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && (displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND)) {
            float pitch = mc.player.getXRot();
            if (Float.isNaN(pitch)) pitch = 0.0f;

            float lookDownAmount = Mth.clamp(pitch / 90.0f, 0.0f, 1.0f);
            float yShift = lookDownAmount * 0.3f;
            float zShift = 0.0f;

            ItemStack mainHand = mc.player.getMainHandItem();
            ItemStack offHand = mc.player.getOffhandItem();

            boolean holdingBoth = mainHand.getItem() == stack.getItem() && offHand.getItem() == stack.getItem();

            if (holdingBoth) {
                if (displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND) zShift = 0.08f;
                else zShift = -0.08f;
            }
            poseStack.translate(0, yShift, zShift);
        }
    }

    /**
     * {@link ItemSurfaceSpec} どおりに面を置いて描画する（一人称の見やすさ補正を含む）。
     * BEWLR の {@code renderByItem} からはこれを呼ぶだけでよい（公開の口は {@code Surfaces.drawItem}）。
     *
     * @return 何かを描いたか
     */
    public static boolean renderSurface(
            ItemStack stack, ItemDisplayContext displayContext,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            ItemSurfaceSpec spec
    ) {
        poseStack.pushPose(); // 見やすさの補正を、呼び手が後に描くものへ残さない
        // GUI（ホットバー・インベントリのスロット）にも描く。入力は受けないのでホバーや音は抜き、アニメーションだけ動かす
        if (spec.handShift()) applyFirstPersonHandShift(stack, displayContext, poseStack);
        // 画面の大きさはセッションを読み込んだときの解像度。仕様の解像度は、セッションがまだ無いときの代わり
        String sessionId = ItemSessions.sessionOf(stack);
        SessionContext session = sessionId != null ? ClientWebManager.getSession(sessionId) : null;
        com.nishiyu.enderframelib.client.SessionFrame committed = session != null ? session.frame() : null; // 確定したフレームの大きさ（M3f-9b）
        float aspect = committed != null && committed.width() > 0
                ? (float) committed.height() / committed.width()
                : (float) spec.virtualHeight() / spec.virtualWidth();
        float[] origin = ItemSurfacePlacement.origin(spec, displayContext, aspect);
        boolean drawn = renderWebOnItem(stack, displayContext, poseStack, buffer, packedLight,
                origin[0], origin[1], origin[2],
                spec.yRotDegrees(), ItemSurfacePlacement.width(spec, displayContext));
        poseStack.popPose();
        return drawn;
    }

    /** アイテムの指定位置・サイズにWebセッションのUIを描画する */
    private static boolean renderWebOnItem(
            ItemStack stack, ItemDisplayContext displayContext,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            float screenOriginX, float screenOriginY, float screenOriginZ,
            float yRotDegrees, float physicalWidthInBlocks
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (!ItemSessions.mayShow(mc, stack)) return false;

        String sessionId = ItemSessions.sessionOf(stack);
        if (sessionId == null) return false;

        SessionContext session = SurfaceRenderer.open(sessionId);
        // レイアウトの画面サイズはセッションを読み込んだときの解像度
        com.nishiyu.enderframelib.client.SessionFrame committed = session != null ? session.frame() : null; // 確定したフレームの大きさ（M3f-9b）
        if (committed == null || !committed.hasScene()) return false;
        int layoutW = committed.width();
        int layoutH = committed.height();

        poseStack.pushPose();
        poseStack.translate(screenOriginX, screenOriginY, screenOriginZ);
        if (yRotDegrees != 0f) {
            poseStack.mulPose(Axis.YP.rotationDegrees(yRotDegrees));
        }

        float scale = physicalWidthInBlocks / (float) layoutW;
        poseStack.scale(scale, -scale, scale);

        boolean playAudio = (displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND ||
                displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND ||
                displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND ||
                displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND);

        SurfaceGeometry geometry = SurfaceGeometry.ofVirtual(layoutW, layoutH, physicalWidthInBlocks);
        SurfaceStyle style = SurfaceStyle.item(packedLight)
                .withAudio(new SurfaceStyle.Audio(playAudio, true, null));
        // GUI（ホットバー・インベントリのスロット）は入力を受けないのでホバーを抜く
        boolean drawn = SurfaceRenderer.draw(sessionId, geometry, style, poseStack, buffer);

        poseStack.popPose();
        return drawn;
    }

    /** 開いた地図に重ねる面の登録。{@code predicate} に合う地図に {@code spec} の面を描く。先に登録した方が優先。 */
    private record MapOverlay(Predicate<ItemStack> predicate, ItemSurfaceSpec spec) {}

    private static final List<MapOverlay> MAP_OVERLAYS = new CopyOnWriteArrayList<>();

    public static void registerMapOverlay(Predicate<ItemStack> predicate, ItemSurfaceSpec spec) {
        MAP_OVERLAYS.add(new MapOverlay(predicate, spec));
    }

    /** 地図 {@code stack} に重ねる面の置き方（無ければ null）。 */
    static @Nullable ItemSurfaceSpec mapSurface(ItemStack stack) {
        for (MapOverlay overlay : MAP_OVERLAYS) {
            if (ModCode.holds(overlay.predicate(), stack, "the map condition", "no page is drawn on the maps it fails for")) return overlay.spec();
        }
        return null;
    }

    /**
     * 一人称で開いた地図の上に、登録された面を重ねる。{@code ItemInHandRenderer.renderMap} の末尾から呼ばれる。
     * その時点の座標系は地図の 1px が 1 単位（左上が原点、x 右・y 下、0..128）で、手前は -z。
     * 面の置き方は {@link ItemSurfaceSpec} のとおり（地図の幅を 1 としたアイテム空間で解釈する）。
     */
    public static void renderWebOnMap(ItemStack stack, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        ItemSurfaceSpec spec = mapSurface(stack);
        if (spec == null) return;

        String sessionId = ItemSessions.sessionOf(stack);
        if (sessionId == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (!ItemSessions.mayShow(mc, stack)) return;

        SessionContext session = SurfaceRenderer.open(sessionId);
        com.nishiyu.enderframelib.client.SessionFrame committed = session != null ? session.frame() : null; // 確定したフレームの大きさ（M3f-9b）
        if (committed == null || !committed.hasScene() || committed.width() <= 0 || committed.height() <= 0) return;

        int layoutW = committed.width();
        int layoutH = committed.height();
        float aspect = (float) layoutH / layoutW;
        float physicalWidth = spec.widthBlocks();
        float[] origin = ItemSurfacePlacement.origin(spec, ItemDisplayContext.NONE, aspect);
        float scale = physicalWidth / layoutW;
        SurfaceGeometry geometry = SurfaceGeometry.ofVirtual(layoutW, layoutH, physicalWidth);

        poseStack.pushPose();
        poseStack.scale(128f, 128f, 128f);
        // アイテム空間は y が上向き・手前が +z。地図は y が下向き・手前が -z なので、上端の y と z を読み替える
        poseStack.translate(origin[0], 1f - origin[1], -(0.02f / 128f) - spec.zOffset() / 128f);
        if (spec.yRotDegrees() != 0f) poseStack.mulPose(Axis.YP.rotationDegrees(spec.yRotDegrees()));
        poseStack.scale(scale, scale, -scale);

        SurfaceRenderer.draw(sessionId, geometry, SurfaceStyle.overlay(packedLight), poseStack, buffer);

        poseStack.popPose();
    }
}
