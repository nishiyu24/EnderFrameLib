package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * ワールド内（ブロック面・アイテム・HUD）の入力ホスト。
 *
 * <p>ホスト固有の仕事は「ブロック面のどこを指しているか」を Web 座標へ直すことと、マウスの押下・解放を
 * tick に合わせて 1 回だけ配送することだけ。イベントの合成はすべて {@link SessionInput} が行う
 * （STRUCTURE_PLAN S4）。ここに残る static メソッドは、既存の呼び出し側とテストのための互換の窓口。</p>
 */
public class ClientScreenInteractionManager {

    @FunctionalInterface
    public interface IClientEventCallback {
        boolean onEvent(String sessionId, String elementId, String eventName, String actionName, String value);
    }

    /**
     * セッションに紐づかない全体向けの受け皿（試験だけが使う）。画面ごとの受け皿は
     * {@link SessionInput#setLocalEventCallback} が持つので、ここは画面の開閉では書き換わらない。
     */
    private static final java.util.List<IClientEventCallback> GLOBAL_EVENT_CALLBACKS = new java.util.concurrent.CopyOnWriteArrayList<>();
    /**
     * 画面（{@code EnderScreenDelegate}）ごとの受け皿。{@code sessionId} で引くので、セッションが作り直されても、
     * 別の画面を開いても互いに上書きしない。
     */
    private static final java.util.Map<String, IClientEventCallback> SESSION_EVENT_CALLBACKS = new java.util.concurrent.ConcurrentHashMap<>();
    /** サーバーへの出口（試験は替える）。 */
    private static volatile Consumer<CustomPacketPayload> serverSender = PacketDistributor::sendToServer;

    /** 全体向けの受け皿を足す。{@code null} は何もしない。同じものは重ねて登録しない。 */
    public static void setClientEventCallback(IClientEventCallback callback) {
        if (callback != null && !GLOBAL_EVENT_CALLBACKS.contains(callback)) GLOBAL_EVENT_CALLBACKS.add(callback);
    }
    public static void removeClientEventCallback(IClientEventCallback callback) { GLOBAL_EVENT_CALLBACKS.remove(callback); }
    static void setSessionEventCallback(String sessionId, IClientEventCallback callback) {
        if (sessionId != null && callback != null) SESSION_EVENT_CALLBACKS.put(sessionId, callback);
    }
    public static void clearSessionEventCallback(String sessionId, IClientEventCallback callback) {
        if (sessionId != null) SESSION_EVENT_CALLBACKS.remove(sessionId, callback);
    }
    static IClientEventCallback sessionEventCallback(String sessionId) { return SESSION_EVENT_CALLBACKS.get(sessionId); }
    static boolean dispatchGlobalEvent(String sessionId, String elementId, String eventName, String actionName, String value) {
        for (IClientEventCallback callback : GLOBAL_EVENT_CALLBACKS) {
            if (callback.onEvent(sessionId, elementId, eventName, actionName, value)) return true;
        }
        return false;
    }
    /** サーバーへの出口を替える（{@code null} で既定に戻す）。 */
    public static void setServerSender(Consumer<CustomPacketPayload> sender) { serverSender = sender != null ? sender : PacketDistributor::sendToServer; }
    /** 送るのは Minecraft のスレッド（論理のスレッドからも呼ばれる。M3f-9b。決定 CE ④）。1 つのパケットに書けない長さの操作は送らない。 */
    public static void sendToServer(CustomPacketPayload packet) {
        if (packet instanceof UiActionC2SPacket action && !action.fits()) {
            EnderFrameLib.LOGGER.warn("[EnderFrameLib] the action '{}' of UI '{}' is too long to send ({} characters)",
                    action.action(), action.instanceId(), action.value().length());
            return;
        }
        ClientLogicThreads.toGame(() -> serverSender.accept(packet));
    }
    /**
     * ボタンクリックなどの対話時に Minecraft の既定 UI 効果音（クリック音など）を再生するかどうかを設定する。
     *
     * @param enable 既定の効果音を有効にする場合は {@code true}
     */
    public static void setEnableDefaultUiSounds(boolean enable) { com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig.CURRENT.enableDefaultUiSounds = enable; }

    /**
     * ボタンクリックなどの対話時に Minecraft の既定 UI 効果音（クリック音など）を再生するかどうかを取得する。
     *
     * @return 既定の効果音が有効な場合は {@code true}
     */
    public static boolean isEnableDefaultUiSounds() { return com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig.CURRENT.enableDefaultUiSounds; }

    /** 要素 {@code el} を押した音（{@code data-sound}・{@code data-sound-pitch}。無ければ押せる要素だけ既定のクリック音）。論理の側から呼ぶ。 */
    public static void playElementSound(io.github.bulixengine.web.Element el) {
        if (el == null) return;
        String soundId = el.getAttribute("data-sound");
        if ("none".equalsIgnoreCase(soundId)) return;
        float pitch = 1.0f;
        String pitchStr = el.getAttribute("data-sound-pitch");
        if (pitchStr != null && !pitchStr.isEmpty()) {
            try { pitch = Float.parseFloat(pitchStr); } catch (NumberFormatException ignored) {}
        }
        if (soundId != null && !soundId.isEmpty()) {
            try {
                SoundEvent se = BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.parse(soundId));
                if (se != null) {
                    float p = pitch;
                    playUiSound(() -> se, p);
                    return;
                }
            } catch (Exception ignored) {}
        }
        if (isEnableDefaultUiSounds() && isInteractive(el)) {
            float p = pitch;
            playUiSound(() -> SoundEvents.UI_BUTTON_CLICK.value(), p);
        }
    }

    /** 押すと動く要素か（ボタン・チェック類・一覧・インラインの {@code onclick}）。 */
    private static boolean isInteractive(io.github.bulixengine.web.Element el) {
        String tag = el.getLocalName();
        if ("button".equalsIgnoreCase(tag) || "select".equalsIgnoreCase(tag) || el.getAttribute("onclick") != null) return true;
        if (el instanceof io.github.bulixengine.web.HTMLInputElement in) {
            String type = in.getType();
            return "checkbox".equals(type) || "radio".equals(type) || "button".equals(type) || "submit".equals(type) || "reset".equals(type);
        }
        return false;
    }

    /** 音は Minecraft のスレッドで鳴らす（M3f-9b。クライアントが無い環境では鳴らさない）。 */
    private static void playUiSound(java.util.function.Supplier<SoundEvent> sound, float pitch) {
        ClientLogicThreads.toGame(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) mc.getSoundManager().play(SimpleSoundInstance.forUI(sound.get(), pitch));
        });
    }

    // 世界の面・見えない入力の画面の入力の口（M6f-7C。ビューの入力の口 {@link SessionInput} へ渡す。答えは論理の側が空いていればその場で、
    // 塞がっていれば描いたフレームから）。頁の無い面への入力は捨てる: 入力は頁を作らない（EF3-13。作るのは、面を描く側と開く側だけ）

    /** 開いているセッションに文書がまだ無ければ、サーバーへ頁を頼む。閉じたセッションは作り直さない（EF8-1）。 */
    public static void ensureSynced(String sessionId) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null || session.hasDocument()) return; // 面を描くたびに呼ばれる。文書があれば論理の列に何も入れない（EF3-8）
        session.post(session::requestSyncIfEmpty);
    }

    /** 照準の当たっている点（tick ごと。ビューの CSS px）。 */
    public static void handleHover(String sessionId, double pixelX, double pixelY) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null) session.input().hover(pixelX, pixelY);
    }

    public static boolean handleClick(String sessionId, double pixelX, double pixelY) {
        return handleClick(sessionId, pixelX, pixelY, 0);
    }

    /** GLFW のボタン {@code button} の押下。面が押下を使ったか。 */
    public static boolean handleClick(String sessionId, double pixelX, double pixelY, int button) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        return session != null && session.input().press(pixelX, pixelY, button);
    }

    /** 押したままの移動。押下を捕捉している・要素の上なら使った。 */
    public static boolean handleDrag(String sessionId, double pixelX, double pixelY) {
        SessionContext s = ClientWebManager.getSession(sessionId);
        if (s == null) return false;
        s.input().move(pixelX, pixelY);
        return s.view().input().pointerCapture().isPresent() || s.input().hitAt(pixelX, pixelY).isPresent();
    }

    /** 左ボタンを {@code (pixelX, pixelY)} で離す。 */
    public static void handleRelease(String sessionId, double pixelX, double pixelY, int hostButton) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null) session.input().release(pixelX, pixelY, hostButton);
    }

    /** ホイール（Minecraft の目盛り）。面が使ったか。 */
    public static boolean handleScroll(String sessionId, double pixelX, double pixelY, double deltaX, double deltaY) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        return session != null && session.input().wheel(pixelX, pixelY, deltaX, deltaY);
    }

    /** ポインターが面を離れた。 */
    public static void handleLeave(String sessionId) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null) session.input().leave();
    }
}
