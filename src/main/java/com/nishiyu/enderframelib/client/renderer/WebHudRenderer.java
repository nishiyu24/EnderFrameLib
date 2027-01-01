package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.client.ClientLocalEnvProvider;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.HudTemplateConfig;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.PageTool;
import com.nishiyu.enderframelib.client.TrackerEntry;
import com.nishiyu.enderframelib.client.WatchedEntities;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.network.EntitiesAround;
import com.nishiyu.enderframelib.network.TrackedKind;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class WebHudRenderer {

    private static final float VIRTUAL_HEIGHT = 720.0f;

    private WebHudRenderer() {}

    /** HUD と追跡表示を動かし始める（クライアントの起動が 1 度呼ぶ）。 */
    public static void register(ClientEvents events) {
        // HUD の論理（同期・大きさ・テンプレートのデータ・購読）は描画の前、描画キューの消化（ClientWebManager#beginFrame）より先（M4-6b）
        events.frameStartFirst(WebHudRenderer::onFrameStart);
        events.tickEnd(WebHudRenderer::onClientTick);
        events.hud(graphics -> draw(graphics, false));
        events.aboveEverything(WebHudRenderer::hasFront, graphics -> draw(graphics, true));
        events.world(stage -> TrackerRenderer.draw(stage, HudList.visible(Minecraft.getInstance())));
    }

    /**
     * ワールドを離れた（{@link com.nishiyu.enderframelib.client.ClientWorld#leave}。M6f-7H-7B）: 追跡表示の板（ビュー）を閉じ、サーバーが
     * 送った値を捨てる。
     */
    public static void leaveWorld() {
        TrackerRenderer.leaveWorld();
        WatchedEntities.leaveWorld();
    }

    /** 見えている HUD と追跡表示が要る値（EF3-12）。同じ種類の追跡表示は 1 つにまとめる。 */
    static WatchEntitiesC2SPacket wanted(List<String> visible) {
        Set<String> target = new LinkedHashSet<>();
        Map<TrackedKind, Double> radius = new EnumMap<>(TrackedKind.class);
        Map<TrackedKind, Set<String>> paths = new EnumMap<>(TrackedKind.class);
        for (String id : visible) {
            SessionContext session = ClientWebManager.getSession(id);
            if (session == null) continue;
            HudTemplateConfig hud = session.hud().config();
            if (hud != null) target.addAll(hud.requireNbt);
            TrackerEntry tracker = session.hud().tracker();
            if (tracker == null || tracker.config.requireNbt.isEmpty()) continue;
            radius.merge(tracker.config.kind, tracker.config.radius, Math::max);
            paths.computeIfAbsent(tracker.config.kind, k -> new LinkedHashSet<>()).addAll(tracker.config.requireNbt);
        }
        List<EntitiesAround> around = new ArrayList<>();
        paths.forEach((kind, names) -> around.add(new EntitiesAround(kind, radius.get(kind), limited(names))));
        return new WatchEntitiesC2SPacket(limited(target), around);
    }

    private static List<String> limited(Set<String> paths) {
        return paths.stream().limit(WatchEntitiesC2SPacket.MAX_PATHS).toList();
    }

    /**
     * 1 フレームの HUD の用意（M4-6b。描画の前に {@code RenderFrameEvent.Pre} から）: サーバーとの同期の確認・画面の大きさ・
     * 照準の先のデータをテンプレートへコピーする。コピーした変更は同じフレームの描画キューの消化で絵になる。
     */
    private static void onFrameStart() {
        Minecraft mc = Minecraft.getInstance();
        HudList.frame(mc.screen);
        for (String id : HudList.visible(mc)) {
            SessionContext session = HudList.open(id);
            if (session == null) continue;
            session.stillInUse();
            session.seen();
            startFrame(mc, session);
        }
    }

    /** 見えている HUD と追跡表示が要る値を、変わったときだけサーバーに頼む。 */
    private static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        HudList.expire(Util.getMillis());
        if (mc.player != null) WatchedEntities.want(wanted(HudList.visible(mc)));
    }

    /** 今の窓での HUD のページの大きさ: 高さを {@link #VIRTUAL_HEIGHT} に決め、幅を窓の形に合わせる。 */
    public static PageSize pageSize() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return PageSize.of(1280, (int) VIRTUAL_HEIGHT, 1f);
        int height = mc.getWindow().getGuiScaledHeight();
        float dpr = (float) (height / VIRTUAL_HEIGHT * mc.getWindow().getGuiScale());
        return PageSize.of((int) (VIRTUAL_HEIGHT * ((float) mc.getWindow().getGuiScaledWidth() / height)), (int) VIRTUAL_HEIGHT, Math.max(1f, dpr));
    }

    private static void startFrame(Minecraft mc, SessionContext session) {
        PageSize size = pageSize();
        if (session.width() != size.width() || session.height() != size.height()) session.requestResize(size.width(), size.height());
        // 照準の先のデータとテンプレート変数は Minecraft のスレッドで tick ごとに集め、変わったときだけ渡す。DOM を書くのはセッションの論理のスレッド（M3f-9b）
        Map<String, String> data = null, env = null;
        HudTemplateConfig hud = session.hud().config();
        if (hud != null && session.hud().nextTick(mc.gui.getGuiTicks())) {
            Map<String, String> now = HudValues.target(mc, hud.use);
            if (!now.equals(session.hud().lastData())) {
                session.hud().lastData(new HashMap<>(now));
                data = now;
                env = ClientLocalEnvProvider.captureCurrentEnv();
            }
        }
        if (data == null) return; // 変わらない HUD は休ませる（EF3-1）
        Map<String, String> d = data, e = env;
        session.post(() -> com.nishiyu.enderframelib.client.HudLogic.frameStart(session, d, e));
    }

    /** HUD の描画の側（M4-6b）: ビューの不変のフレームの値を描くだけ。{@code front} なら、開いている画面の手前に出すものだけ（EF14-3）。 */
    private static void draw(GuiGraphics graphics, boolean front) {
        Minecraft mc = Minecraft.getInstance();
        for (String id : HudList.layer(HudList.visible(mc), front)) renderHudElements(PageCanvas.hud(graphics), mc, id);
    }

    private static boolean hasFront() {
        return HudList.anyForFront() && !HudList.layer(HudList.visible(Minecraft.getInstance()), true).isEmpty();
    }

    private static void renderHudElements(PageCanvas canvas, Minecraft mc, String screenKey) {
        SessionContext session = ClientWebManager.getSession(screenKey);
        com.nishiyu.enderframelib.client.SessionFrame committed = session != null ? session.frame() : null;
        if (committed == null || !committed.hasScene()) return;
        PageSize size = pageSize();
        if (session.hud().size().waits(session, size.width(), size.height())) return; // 前の窓の大きさで組んだフレームは、要素が違う場所に出る（EF8-7）
        // data-mount-entity の要素は HUD に描かない（SurfaceStyle#hud の除く節。省くのは自分を塗る部品だけで、節〔子の原点・層〕は残す。
        // 列を絞らずフレームの値で省くので、静止したフレームは描画器が前の画素を使い回せる。M3b-4c-2b-1）

        float scale = mc.getWindow().getGuiScaledHeight() / VIRTUAL_HEIGHT;
        canvas.push(0, 0, scale);
        // 板の大きさは、確定したフレームのビューポートのまま（M3f-9a・M3f-9b）
        SurfaceRenderer.drawView(screenKey, SurfaceStyle.hud(), canvas);
        canvas.flush();
        canvas.pop();
        HudList.seen(screenKey);
        PageTool.get().drawn(session, 0, 0, scale);
    }

    /** 追跡表示の、出している板の数。 */
    public static int trackerBoards() {
        return TrackerRenderer.boards();
    }
}
