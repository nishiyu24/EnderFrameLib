package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.ClientFrameClock;
import com.nishiyu.enderframelib.client.InGameProfiler;
import com.nishiyu.enderframelib.client.PageRequests;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import com.nishiyu.enderframelib.client.renderer.surface.Repaint;
import com.nishiyu.enderframelib.client.renderer.surface.RepaintTurns;
import com.nishiyu.enderframelib.client.renderer.surface.ShaderPack;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceDetail;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceFog;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.config.WorldSharpness;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.host.TextureHandle;
import io.github.bulixengine.host.View;
import io.github.bulixengine.host.ViewOutput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Minecraft の中の面を描く唯一の描画: セッションのビュー（公開の {@link View}。エンジンの計画書 §2.5 の M6f-7C）が確定したフレームを、ビューの
 * 描画器か、別の細かさの追加の出力（{@link View#openOutput}）で描き、結果の共有テクスチャ（{@link View#texture()}）を 1 枚の板として貼る。
 *
 * <p>ビューの描画器は Minecraft の GL コンテキストとテクスチャを共有する見えないコンテキストで動く（{@code View.Builder#hostDevice}）。
 * 描いた結果は共有テクスチャなので、読み戻さずにそのまま貼れる。Minecraft だけが描ける中身（アイテム・エンティティ・プレイヤーの頭・
 * {@code <mc-scene>}・ビットマップ書体）はビューが描く途中に公開の拡張の口（{@link McContent}・{@code McHostFont}）が Minecraft の文脈でテクスチャへ描く（{@link McDrawing}。M6f-7F）。キャレット・選択・一覧・ツールチップは
 * エンジンが描く。ゴーストの品物（{@code data-ghost-item}）は板の上に Minecraft の品物として重ねる（{@link #drawGhosts}）。
 *
 * <p>描けなかった（GL の失敗など）面は、間を空けて試し直し（{@link SurfaceRetry}）、その間は「表示できません」の板を出す
 * （{@link SurfaceRenderer}）。原因は同じ文書につき 1 度だけ記録する。
 */
public final class MinecraftHostSurface {
    /**
     * 使っていない追加の出力（{@link #IDLE_MS} 以上描いていない）は、この数まで残す（また見たときに作り直さない）。
     * 描いている最中の出力はこの数に関係なく残す。
     */
    static final int KEEP_IDLE = 8;
    /**
     * 描いている出力でも、これを超えたら古い順に閉じる。追加の出力の数だけを抑える: ビュー自身の描画先は、ビューを閉じるまで返らない（GL は、追加の出力
     * だけで描いても持つ）。画素の量は、頁ごと閉じて抑える（{@code PageMemory}）。
     */
    static final int HARD_MAX = 32;
    /** この時間描いていない出力を「使っていない」とみなす。 */
    static final long IDLE_MS = 2000;
    private static final int MAX_TEXTURE_SIDE = 4096;
    /** ゴーストの品物の大きさ（CSS px）と不透明度（Minecraft のスロットの品物と同じく、ページの全ての上に重なる）。 */
    static final int GHOST_SIZE = 16;
    static final float GHOST_OPACITY = 0.85f;

    private record Key(String sessionId, int dprMilli) {
        static Key of(String sessionId, float dpr) { return new Key(sessionId, Math.round(dpr * 1000)); }
    }
    /** 試し直しを決める単位（同じセッション・同じ大きさの面）。 */
    private record FailureKey(String sessionId, int w, int h) {}

    /**
     * 1 つの面の描画先（ビューの描画器か追加の出力）と、その面だけの描画の側の状態。描画スレッドだけが触る。
     */
    private static final class Surface {
        final SessionContext owner;
        /** 追加の出力（null ならビューの描画器）。 */
        final ViewOutput output;
        double lastUsed;
        Repaint repaint = Repaint.NEVER;
        /** 描き直した後、まだミップマップを作り直していない（ワールドで貼る前に作る）。 */
        boolean mipsStale;
        final SurfaceDetail detail = new SurfaceDetail();
        /** 描く順番を待つ間に、音を進めた時刻。 */
        double lastMedia = Double.NEGATIVE_INFINITY;

        Surface(SessionContext owner, ViewOutput output, double now) {
            this.owner = owner;
            this.output = output;
            this.lastUsed = now;
        }

        boolean render(FrameSnapshot frame, double now, java.util.Collection<io.github.bulixengine.host.ElementHandle> hidden) {
            return output != null ? output.render(frame, now, hidden) : owner.view().render(frame, now, hidden);
        }

        Optional<TextureHandle> texture() {
            return output != null ? output.texture() : owner.view().texture();
        }

        void close() {
            if (output != null) output.close();
        }
    }

    private static final Map<Key, Surface> SURFACES = new LinkedHashMap<>(16, 0.75f, true);
    /** 描けなかった面と、次に試す時刻。描けたら消す。 */
    private static final Map<FailureKey, SurfaceRetry> FAILED = new java.util.HashMap<>();

    /** 描くもの: ビューと、その文書の版。替わったらすぐ試し直す。 */
    private record Subject(SessionContext session, int document) {}
    /** ワールドの面をミップマップで読むか（切り分け用に {@code -Denderframe.surface.mipmaps=false} で以前の最近傍）。 */
    private static final boolean MIPMAPS = !"false".equals(System.getProperty("enderframe.surface.mipmaps"));
    /** 斜めから見たときの異方性フィルタの上限（使えなければ 0）。 */
    private static float anisotropy = -1f;
    /** ワールドの面を描き直す順番。 */
    private static final RepaintTurns<Surface> TURNS = new RepaintTurns<>();

    private MinecraftHostSurface() {}

    /** 追加の出力と、Minecraft が描いた中身をすべて捨てる（資源の再読み込み・ワールドを離れるとき）。 */
    public static void release() {
        clear();
        com.nishiyu.enderframelib.client.media.ScreenSpeakers.clear(); // 画面とスピーカーの結び（描くたびに結び直す）
    }

    /** 面を描く。描いたら {@code true}。描画スレッドでない・テクスチャが無い・描けなかったなら何も描かず {@code false}。 */
    static boolean draw(PaintRequest pass) {
        if (!RenderSystem.isOnRenderThread()) return false;
        SessionContext session = pass.session();
        String id = session.sessionId();
        View view = session.view();
        // 面の大きさ（姿勢の単位）。テクスチャ（ビューの CSS px）をこの大きさに貼る
        int w = pass.width();
        int h = pass.height();
        if (w <= 0 || h <= 0 || view.isClosed() || isFailing(pass)) return false;
        try {
            boolean world = !pass.screenSpaceText();
            Looks looks = world ? looks(pass, w, h) : null;
            int every = world && !pass.frame().video() ? SurfaceDetail.frameMs(pass.frameMs(), looks.share) : pass.frameMs(); // 動画の頁は間を空けない
            float wanted = world ? worldDensity(session, looks) : Math.max(1f, devicePixelRatio(pass));
            float dpr = withinTexture(wanted, view.width(), view.height());
            Surface surface = surfaceFor(session, dpr);
            session.audioPlace(new com.nishiyu.enderframelib.client.media.AudioPlace(pass.playAudio(), pass.is2DAudio(), pass.audioPos()));
            double now = ClientFrameClock.now();
            session.drawn(now, every);
            McDrawing.pass(world, now);
            McDrawing.hostContext(); // 描き手が Minecraft の中身を描くときに戻る文脈（エンジンは自分の文脈で描く）
            flushPending(pass.buffer());
            long frame = pass.frame().committed().frameNumber();
            double urgency = world ? surface.repaint.age(now) * SurfaceDetail.weight(looks.share) : 0;
            if (!TURNS.grants(surface, surface.repaint.next(now, every, frame, world, session.inUse(now), session.stats().repaints() > 0), urgency)) {
                // 描き直してから間もないか、順番待ち: 描かずに前のテクスチャを貼る（動くページの毎フレームの描き直しを間引く）
                if (!surface.repaint.painted()) return false; // まだ 1 度も描いていない面は、順番が来たら出す
                if (pass.frame().video() && surface.repaint.soundDue(now, surface.lastMedia, pass.frameMs())) {
                    surface.lastMedia = now;
                    view.stepMedia(); // 音は描くときに進むので、待つ間も途切れさせない
                }
                InGameProfiler.PROFILER.end(com.nishiyu.enderframelib.client.HostStageTimes.Stage.CORE_SKIPPED, InGameProfiler.PROFILER.begin(com.nishiyu.enderframelib.client.HostStageTimes.Stage.CORE_SKIPPED));
            } else {
                long tRender = InGameProfiler.PROFILER.begin(com.nishiyu.enderframelib.client.HostStageTimes.Stage.CORE_RENDER);
                try {
                    boolean changed = surface.render(pass.frame().committed(), now, pass.hidden()); // 変わっていなければビューが描かない
                    surface.repaint = surface.repaint.after(now, frame, changed);
                    if (changed) {
                        surface.mipsStale = true;
                        session.stats().repainted(now);
                        if (world) TURNS.painted();
                    }
                } finally {
                    McDrawing.frameDone();
                    InGameProfiler.PROFILER.end(com.nishiyu.enderframelib.client.HostStageTimes.Stage.CORE_RENDER, tRender);
                }
            }
            Optional<TextureHandle> tex = surface.texture();
            if (tex.isEmpty()) return false; // CPU のビュー（ゲームの外）
            long tBlit = InGameProfiler.PROFILER.begin(com.nishiyu.enderframelib.client.HostStageTimes.Stage.CORE_BLIT);
            try {
                drawTexture(surface, (int) tex.get().handle(), pass.poseStack().last().pose(), w, h, world, pass.opacity());
            } finally {
                InGameProfiler.PROFILER.end(com.nishiyu.enderframelib.client.HostStageTimes.Stage.CORE_BLIT, tBlit);
            }
            drawGhosts(pass, w / (float) view.width(), h / (float) view.height());
            FAILED.remove(new FailureKey(id, w, h));
            session.stats().drawn(now, dpr);
            return true;
        } catch (Throwable t) {
            boolean report = FAILED.computeIfAbsent(new FailureKey(id, w, h), k -> new SurfaceRetry())
                    .failed(new Subject(session, session.documentVersion()), ClientFrameClock.now(), t);
            if (report) EnderFrameLib.LOGGER.error("[EnderFrameLib] failed to draw surface '{}'", id, t);
            session.stats().failed(t);
            dropSession(id);
            return false;
        }
    }

    /** フレームの終わり（{@code RenderFrameEvent.Post}。描画スレッド）。 */
    public static void frameEnd() { TURNS.endFrame(); }

    /** 面 {@code pass} は描けなかったばかりで、まだ試し直さないか（描画スレッド）。 */
    static boolean isFailing(PaintRequest pass) {
        SurfaceRetry retry = FAILED.get(new FailureKey(pass.sessionId(), pass.width(), pass.height()));
        return retry != null && !retry.due(new Subject(pass.session(), pass.session().documentVersion()), ClientFrameClock.now());
    }

    private static float withinTexture(float dpr, int width, int height) { return Math.min(dpr, (float) MAX_TEXTURE_SIDE / Math.max(width, height)); }

    /** 世界の面 {@code blocks}（頁を頼んだ面。分からなければ null）に初めて描くときの、頁の大きさ。 */
    public static PageSize pageSize(int width, int height, PageRequests.@org.jetbrains.annotations.Nullable Blocks blocks) {
        PageSize size = PageSize.of(width, height, SurfaceDetail.FINE);
        Minecraft mc = Minecraft.getInstance();
        float dpr = mc == null ? SurfaceDetail.FINE : SurfaceDetail.initial(EnderFrameBuiltInConfig.CURRENT.worldSharpness, size.width(), size.height(),
                blocks == null ? 0 : blocks.width(), blocks == null ? 0 : blocks.height(), mc.getWindow().getHeight(), mc.options.fov().get());
        return new PageSize(size.width(), size.height(), withinTexture(dpr, size.width(), size.height()));
    }

    /**
     * 面の 1 px が画面の何画素か。画面に平行な面（GUI・HUD）は姿勢の倍率 × GUI の倍率で、テクスチャを画面と 1 対 1 で貼る
     * （GUI の倍率だけを使うと、1 CSS px が画面の 1 画素の画面では 3 倍などで描いてから縮めて貼ることになり、
     * 最近傍で縮めたときにビットマップ書体の細い画素の列が落ちていた）。ワールドの面は {@link #worldDensity}。
     */
    static float devicePixelRatio(PaintRequest pass) {
        Matrix4f pose = pass.poseStack().last().pose();
        float scale = (float) Math.hypot(pose.m00(), pose.m01());
        return (float) (scale * Minecraft.getInstance().getWindow().getGuiScale());
    }

    /** 世界の面の映り方: 面の 1 px が窓の何画素か（{@code pixels}）と、長い辺が窓の高さの何割か（{@code share}）。 */
    private record Looks(double pixels, double share) {
        /** 距離が無い（正射影。GUI のスロットの品物・シェーダーの影）: 回数は減らさず、細かさは変えない。 */
        static final Looks FLAT = new Looks(0, 1);
    }

    /** 今の射影（望遠鏡で覗いた倍率も入る）で、面の中心までの距離から求める。斜めから見た縮みは数えない。 */
    private static Looks looks(PaintRequest pass, int w, int h) {
        Matrix4f projection = RenderSystem.getProjectionMatrix(), pose = pass.poseStack().last().pose();
        if (projection.m33() != 0f) return Looks.FLAT;
        double unit = Math.sqrt(pose.m00() * pose.m00() + pose.m01() * pose.m01() + pose.m02() * pose.m02());
        double share = SurfaceDetail.share(unit, projection.m11(), pose.transformPosition(w / 2f, h / 2f, 0f, new Vector3f()).length()); // 面の 1 px
        return new Looks(share * Minecraft.getInstance().getWindow().getHeight(), share * Math.max(w, h));
    }

    /**
     * ワールドの面を描く倍率: 頁を作ったときに選んだ細かさ（{@link #pageSize}）。1 倍の頁に寄って足りなくなったら 2 倍の出力を開き、
     * あとは離れても戻さない（作るたびに止まるので）。遊ぶ人が 1 倍か 2 倍に決めていれば、映り方では選ばない。
     */
    private static float worldDensity(SessionContext session, Looks looks) {
        WorldSharpness choice = EnderFrameBuiltInConfig.CURRENT.worldSharpness;
        float own = session.devicePixelRatio(), fine = withinTexture(SurfaceDetail.FINE, session.view().width(), session.view().height());
        if (own >= fine || choice == WorldSharpness.ONE) return own; // GUI で開いた細かい頁も、そのまま使う（同じ頁を 2 つの描画器で描かない）
        if (SURFACES.containsKey(Key.of(session.sessionId(), fine))) return fine;
        Surface current = SURFACES.get(Key.of(session.sessionId(), own));
        boolean finer = SurfaceDetail.finer(choice, own, looks.pixels);
        if (current == null) return finer ? fine : own;
        return finer && (choice == WorldSharpness.TWO || current.detail.lacking(ClientFrameClock.now())) && TURNS.rebuild() ? fine : own;
    }

    /**
     * ゴーストの品物（要素の {@code data-ghost-item}。{@link SessionFrame#ghosts}）を、要素の枠の箱の中央の 16×16 に重ねる（板の上。
     * 画面に平行な面だけ）。品物の中心が要素自身に当たらない（スクロールのポートの外へ出た・ほかの要素に覆われた）ものは描かない。
     */
    private static void drawGhosts(PaintRequest pass, float sx, float sy) {
        SessionFrame f = pass.frame();
        if (f.ghosts().isEmpty() || !pass.screenSpaceText() || !(pass.buffer() instanceof MultiBufferSource.BufferSource bs)) return;
        FrameSnapshot snap = pass.session().shownFrame().orElse(f.committed());
        GuiGraphics g = new GuiGraphics(Minecraft.getInstance(), bs);
        g.pose().last().pose().mul(pass.poseStack().last().pose());
        g.pose().scale(sx, sy, 1f);
        for (GhostPlacement at : ghostPlacements(snap, f.ghosts())) {
            net.minecraft.world.item.ItemStack stack = com.nishiyu.enderframelib.client.gui.WebRecipeViewerBridge.parseItemSpec(at.item());
            if (stack.isEmpty()) continue;
            g.pose().pushPose();
            g.pose().translate((float) at.x(), (float) at.y(), 1f);
            RenderSystem.setShaderColor(1f, 1f, 1f, GHOST_OPACITY);
            g.renderFakeItem(stack, 0, 0);
            g.pose().popPose();
        }
        g.flush();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    private static boolean hits(FrameSnapshot snap, io.github.bulixengine.host.ElementHandle element, double x, double y) {
        return snap.hitTest(x, y).map(hit -> hit.element().equals(element)).orElse(false);
    }

    /** 描くゴーストの品物 1 つ: 品物の指定と、16×16 の左上（ビューの CSS px）。 */
    public record GhostPlacement(String item, double x, double y) {}

    /**
     * フレーム {@code snap} の上でゴーストの品物 {@code ghosts} を置く位置（要素の枠の箱の中央の 16×16）。品物の中心と四隅が要素自身に
     * 当たらない（スクロールのポートからはみ出した・ほかの要素に覆われた）もの・空の指定は除く。
     */
    public static List<GhostPlacement> ghostPlacements(FrameSnapshot snap, List<SessionFrame.Ghost> ghosts) {
        if (snap == null || ghosts.isEmpty()) return List.of();
        List<GhostPlacement> out = new java.util.ArrayList<>(ghosts.size());
        for (SessionFrame.Ghost ghost : ghosts) {
            if (ghost.item() == null || ghost.item().isBlank()) continue;
            DOMRect r = snap.bounds(ghost.element()).orElse(null);
            if (r == null || r.getWidth() <= 0 || r.getHeight() <= 0) continue;
            double cx = r.getX() + r.getWidth() / 2, cy = r.getY() + r.getHeight() / 2;
            double x = cx - GHOST_SIZE / 2.0, y = cy - GHOST_SIZE / 2.0, far = GHOST_SIZE - 0.5;
            // 品物の四隅と中心が要素自身に当たるときだけ描く（重ね描きは切り抜きを持たないので、ポートからはみ出す品物は描かない）
            boolean visible = hits(snap, ghost.element(), cx, cy) && hits(snap, ghost.element(), x + 0.5, y + 0.5)
                    && hits(snap, ghost.element(), x + far, y + 0.5) && hits(snap, ghost.element(), x + 0.5, y + far)
                    && hits(snap, ghost.element(), x + far, y + far);
            if (visible) out.add(new GhostPlacement(ghost.item().trim(), x, y));
        }
        return out;
    }

    /** 頁の 1 部分を貼る所: 頁の {@code (x, y)} から {@code w × h}（CSS px）を、姿勢 {@code pose} の板に。 */
    record Piece(Matrix4f pose, float x, float y, float w, float h) {}

    /** ビュー {@code view} のフレーム {@code frame} を描き、その部分 {@code pieces} を世界へ並びの順に貼る（追跡表示の板。描画スレッド）。 */
    static void drawPieces(View view, FrameSnapshot frame, List<Piece> pieces, MultiBufferSource buffer) {
        if (!RenderSystem.isOnRenderThread() || view.isClosed()) return;
        flushPending(buffer);
        double now = ClientFrameClock.now();
        McDrawing.pass(false, now);
        McDrawing.hostContext();
        try {
            view.render(frame, now);
        } finally {
            McDrawing.frameDone();
        }
        Optional<TextureHandle> tex = view.texture();
        if (tex.isEmpty()) return;
        boolean asText = ShaderPack.inUse();
        float width = view.width(), height = view.height();
        BufferBuilder builder = begin(Tesselator.getInstance(), asText);
        for (Piece p : pieces) addQuad(builder, p.pose, p.w, p.h, p.x / width, p.y / height, (p.x + p.w) / width, (p.y + p.h) / height, asText);
        paste((int) tex.get().handle(), builder.buildOrThrow(), asText);
    }

    /** セッション {@code session} の細かさ {@code dpr} の描画先（ビューの細かさならビューの描画器、違えば追加の出力）。 */
    private static Surface surfaceFor(SessionContext session, float dpr) {
        double now = ClientFrameClock.now();
        Key key = Key.of(session.sessionId(), dpr);
        Surface s = SURFACES.get(key);
        if (s != null && s.owner == session && (s.output == null || !s.output.isClosed())) {
            s.lastUsed = now;
            return s;
        }
        if (s != null) { // セッションが作り直された: 前のビューの出力は閉じてある
            SURFACES.remove(key);
            TURNS.forget(s);
            s.close();
        }
        View view = session.view();
        boolean own = Math.round(session.devicePixelRatio() * 1000) == key.dprMilli();
        if (!own && !hasSurface(session.sessionId())) { // まだ描いていないビュー: ビュー自身の細かさをこの面に合わせる
            session.resize(view.width(), view.height(), dpr);
            own = true;
        }
        s = new Surface(session, own ? null : view.openOutput(dpr), now);
        SURFACES.put(key, s);
        for (Key old : evictions(SURFACES, o -> o.lastUsed, now, key)) {
            Surface gone = SURFACES.get(old);
            if (gone != null && gone.output != null) { // ビュー自身の描画器はビューが持つ
                SURFACES.remove(old);
                TURNS.forget(gone);
                closeQuietly(gone);
            }
        }
        return s;
    }

    private static boolean hasSurface(String sessionId) {
        for (Key k : SURFACES.keySet()) if (k.sessionId().equals(sessionId)) return true;
        return false;
    }

    private static void dropSession(String session) {
        Iterator<Map.Entry<Key, Surface>> it = SURFACES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Key, Surface> e = it.next();
            if (e.getKey().sessionId().equals(session)) {
                it.remove();
                TURNS.forget(e.getValue());
                closeQuietly(e.getValue());
            }
        }
    }

    /** セッション {@code sessionId} を閉じた: その面の状態を捨てる（描画スレッド）。 */
    public static void sessionClosed(String sessionId) {
        if (!RenderSystem.isOnRenderThread()) return;
        dropSession(sessionId);
        FAILED.keySet().removeIf(k -> k.sessionId().equals(sessionId));
    }

    private static void closeQuietly(Surface s) {
        try {
            s.close();
        } catch (Throwable ignored) {
            // 後始末の失敗は握りつぶす
        }
    }

    static void clear() {
        for (Surface s : SURFACES.values()) closeQuietly(s);
        SURFACES.clear();
        TURNS.clear();
        FAILED.clear();
        if (RenderSystem.isOnRenderThread()) McDrawing.clear();
        McPictures.forget();
    }

    /**
     * 新しい面を作った後に閉じる面（{@code table} は古く使った順に並ぶ表）。使っていない面を古い順に {@link #KEEP_IDLE} 個まで減らし、
     * それでも {@link #HARD_MAX} を超えるときだけ、描いている面も古い順に閉じる。{@code keep}（今作った面）は閉じない。表は項目を 1 度だけ
     * 写して決め、引かない（使った順の表は引くと並びが変わり、回している途中なら {@code ConcurrentModificationException}。7H-7D）。
     */
    static <K, V> java.util.List<K> evictions(Map<K, V> table, java.util.function.ToDoubleFunction<V> lastUsed, double now, K keep) {
        java.util.List<K> lruOrder = new java.util.ArrayList<>(table.size());
        Map<K, Double> used = new java.util.HashMap<>();
        for (Map.Entry<K, V> e : table.entrySet()) {
            lruOrder.add(e.getKey());
            used.put(e.getKey(), lastUsed.applyAsDouble(e.getValue()));
        }
        java.util.List<K> out = new java.util.ArrayList<>();
        int size = lruOrder.size();
        for (K k : lruOrder) {
            if (size <= KEEP_IDLE) break;
            if (k.equals(keep) || now - used.get(k) < IDLE_MS) continue;
            out.add(k);
            size--;
        }
        for (K k : lruOrder) {
            if (size <= HARD_MAX) break;
            if (k.equals(keep) || out.contains(k)) continue;
            out.add(k);
            size--;
        }
        return out;
    }

    /** 描きかけの頂点を先に吐き出し、この板との前後関係を保つ。 */
    private static void flushPending(MultiBufferSource buffer) {
        if (buffer instanceof MultiBufferSource.BufferSource bs) bs.endBatch();
    }

    /** 共有テクスチャ {@code tex}（事前乗算・行は上から）を、面の左上を原点とする {@code w × h} の板に貼る。 */
    private static void drawTexture(Surface surface, int tex, Matrix4f pose, int w, int h, boolean world, float opacity) {
        // シェーダーパックは板を頂点の形で見分ける。色だけの板は粒子として光を足されて白く飛ぶので、世界では看板の字の形で渡す（EF7-2）
        boolean asText = world && ShaderPack.inUse();
        if (world && MIPMAPS) useMipmaps(surface, tex);
        paste(tex, quad(Tesselator.getInstance(), pose, w, h, opacity, world && !asText ? fog() : SurfaceFog.NONE, asText), asText); // シェーダーパックは自分で霧を掛ける
        if (world && MIPMAPS) restoreNearest(tex);
    }

    /** 板 {@code mesh} を、テクスチャ {@code tex} で描く。{@code asText} は {@link #begin} に渡した値。 */
    private static void paste(int tex, MeshData mesh, boolean asText) {
        if (asText) Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.setShader(asText ? GameRenderer::getRendertypeTextShader : GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableCull();
        BufferUploader.drawWithShader(mesh);
        if (asText) Minecraft.getInstance().gameRenderer.lightTexture().turnOffLightLayer();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
    }

    /** 頁の全体を貼る板。濃さ {@code opacity} と霧の分だけ、後ろが透ける。 */
    static MeshData quad(Tesselator tesselator, Matrix4f pose, float w, float h, float opacity, SurfaceFog fog, boolean asText) {
        BufferBuilder builder = begin(tesselator, asText);
        for (int i = 0; i < 4; i++) { // 左下・右下・右上・左上
            float x = i == 1 || i == 2 ? 1f : 0f, y = i < 2 ? 1f : 0f;
            Vector3f at = pose.transformPosition(x * w, y * h, 0f, new Vector3f());
            corner(builder.addVertex(at.x, at.y, at.z), x, y, opacity * fog.clear(at.x, at.y, at.z), asText);
        }
        return builder.buildOrThrow();
    }

    /** Minecraft が今、世界に掛けている霧（GUI と手に持った物では、掛けていない）。 */
    private static SurfaceFog fog() {
        return new SurfaceFog(RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd(), RenderSystem.getShaderFogShape() == FogShape.CYLINDER);
    }

    /** 板を並べ始める。{@code asText} なら、Minecraft が光る看板の字や地図を描くのと同じ頂点の形（明るさつき。最大の明るさ）。 */
    private static BufferBuilder begin(Tesselator tesselator, boolean asText) {
        return tesselator.begin(VertexFormat.Mode.QUADS, asText ? DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP : DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    /** テクスチャの {@code (u0, v0)}〜{@code (u1, v1)} を貼る板を 1 枚足す。行は上から（v = 0 が上の辺。描画コアの GL も行を上から持つ）。 */
    private static void addQuad(BufferBuilder builder, Matrix4f pose, float w, float h, float u0, float v0, float u1, float v1, boolean asText) {
        corner(builder.addVertex(pose, 0f, h, 0f), u0, v1, 1f, asText);
        corner(builder.addVertex(pose, w, h, 0f), u1, v1, 1f, asText);
        corner(builder.addVertex(pose, w, 0f, 0f), u1, v0, 1f, asText);
        corner(builder.addVertex(pose, 0f, 0f, 0f), u0, v0, 1f, asText);
    }

    /** テクスチャは事前乗算なので、薄くするときは色も同じだけ下げる。 */
    private static void corner(com.mojang.blaze3d.vertex.VertexConsumer vertex, float u, float v, float opacity, boolean asText) {
        vertex.setUv(u, v).setColor(Math.round(opacity * 255) * 0x01010101);
        if (asText) vertex.setLight(net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
    }

    /**
     * ワールドで貼るテクスチャを、ミップマップと線形補間で読むようにする。描画器のテクスチャは最近傍で読む設定のまま作られるので、
     * 遠く・斜めから見て縮んで映ると画素が間引かれ、細い字がつぶれていた。描き直した後の最初の 1 回だけミップマップを作り直す
     * （待ちは {@link GpuRenderBackend#waitForRender} が GPU 側で済ませている）。
     */
    private static void useMipmaps(Surface surface, int tex) {
        com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(tex);
        if (surface.mipsStale) {
            surface.mipsStale = false;
            org.lwjgl.opengl.GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        }
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        if (anisotropy < 0f) {
            anisotropy = org.lwjgl.opengl.GL.getCapabilities().GL_EXT_texture_filter_anisotropic
                    ? Math.min(8f, GL11.glGetFloat(org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT)) : 0f;
        }
        if (anisotropy > 1f) {
            GL11.glTexParameterf(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT, anisotropy);
        }
    }

    /** 描画器が自分で読むとき（最近傍の前提）のために、読み方を戻す。 */
    private static void restoreNearest(int tex) {
        com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(tex);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        if (anisotropy > 1f) {
            GL11.glTexParameterf(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT, 1f);
        }
    }
}
