package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.core.dom.element.ElementRole;
import com.nishiyu.enderframelib.core.dom.element.StandardElements;
import com.nishiyu.enderframelib.core.dom.element.ElementDefinition;
import com.nishiyu.enderframelib.common.InputSessionState;
import net.neoforged.neoforge.client.event.InputEvent;
import java.util.concurrent.atomic.AtomicInteger;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.event.Event;
import com.nishiyu.enderframelib.core.box.DomValues;
import com.nishiyu.enderframelib.core.dom.node.EventForwardDeclaration;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.paint.scene.SceneHit;
import com.nishiyu.enderframelib.core.paint.scene.SceneLayer;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;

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
     * セッションに紐づかない全体向けの受け皿（下流 MOD・テスト用）。画面ごとの受け皿は
     * {@link SessionInput#setLocalEventCallback} が持つので、ここは画面の開閉では書き換わらない。
     */
    private static final java.util.List<IClientEventCallback> GLOBAL_EVENT_CALLBACKS = new java.util.concurrent.CopyOnWriteArrayList<>();
    /**
     * 画面（{@code EnderScreenDelegate}）ごとの受け皿。{@code sessionId} で引くので、セッションが作り直されても、
     * 別の画面を開いても互いに上書きしない。
     */
    private static final java.util.Map<String, IClientEventCallback> SESSION_EVENT_CALLBACKS = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile Consumer<WebActionC2SPacket> serverActionSender = PacketDistributor::sendToServer;
    private static volatile Consumer<UiActionC2SPacket> uiActionSender = PacketDistributor::sendToServer;
    private static volatile boolean enableDefaultUiSounds = true;
    private static volatile boolean mutateDomOnHover = false;
    private static volatile Function<ItemStack, String> itemSessionIdExtractor = ClientScreenInteractionManager::defaultGetSessionIdFromItem;
    private static volatile BiPredicate<Minecraft, ItemStack> itemRangeValidator = ClientScreenInteractionManager::defaultIsItemInRange;

    /** 全体向けの受け皿を足す。{@code null} は何もしない。同じものは重ねて登録しない。 */
    public static void setClientEventCallback(IClientEventCallback callback) {
        if (callback != null && !GLOBAL_EVENT_CALLBACKS.contains(callback)) GLOBAL_EVENT_CALLBACKS.add(callback);
    }
    public static void removeClientEventCallback(IClientEventCallback callback) { GLOBAL_EVENT_CALLBACKS.remove(callback); }
    static void setSessionEventCallback(String sessionId, IClientEventCallback callback) {
        if (sessionId != null && callback != null) SESSION_EVENT_CALLBACKS.put(sessionId, callback);
    }
    @org.jetbrains.annotations.ApiStatus.Internal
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
    public static void setServerActionSender(Consumer<WebActionC2SPacket> sender) { serverActionSender = sender != null ? sender : PacketDistributor::sendToServer; }
    /** 送るのは Minecraft のスレッド（論理のスレッドからも呼ばれる。M3f-9b。決定 CE ④）。 */
    public static void sendToServer(WebActionC2SPacket packet) { ClientLogicThreads.toGame(() -> serverActionSender.accept(packet)); }
    public static void setUiActionSender(Consumer<UiActionC2SPacket> sender) { uiActionSender = sender != null ? sender : PacketDistributor::sendToServer; }
    public static void sendToServer(UiActionC2SPacket packet) { ClientLogicThreads.toGame(() -> uiActionSender.accept(packet)); }
    /**
     * ボタンクリックなどの対話時に Minecraft の既定 UI 効果音（クリック音など）を再生するかどうかを設定する。
     *
     * @param enable 既定の効果音を有効にする場合は {@code true}
     */
    public static void setEnableDefaultUiSounds(boolean enable) { enableDefaultUiSounds = enable; }

    /**
     * ボタンクリックなどの対話時に Minecraft の既定 UI 効果音（クリック音など）を再生するかどうかを取得する。
     *
     * @return 既定の効果音が有効な場合は {@code true}
     */
    public static boolean isEnableDefaultUiSounds() { return enableDefaultUiSounds; }
    public static void setMutateDomOnHover(boolean mutate) { mutateDomOnHover = mutate; }
    public static boolean isMutateDomOnHover() { return mutateDomOnHover; }

    /**
     * 対象アイテム（{@link ItemStack}）から Web セッション ID を抽出する関数を登録する。
     * <p>
     * 独自コンポーネントや NBT、カスタムタグなどからセッション ID を読み取る下流 Mod 向けの差し込み口。
     * {@code null} を渡すと既定の抽出器に戻る。
     *
     * @param extractor アイテムスタックからセッション ID 文字列を抽出する関数
     */
    public static void setItemSessionIdExtractor(Function<ItemStack, String> extractor) { itemSessionIdExtractor = extractor != null ? extractor : ClientScreenInteractionManager::defaultGetSessionIdFromItem; }
    public static void setItemRangeValidator(BiPredicate<Minecraft, ItemStack> validator) { itemRangeValidator = validator != null ? validator : ClientScreenInteractionManager::defaultIsItemInRange; }

    public record RouterDistanceInfo(long posLong, String dimension, double maxDistSqr) {}

    public static void playElementSound(SceneHit hit) {
        if (hit == null || hit.layer() == null) return;
        DomValues values = hit.layer().values();
        String soundId = values.attr("data-sound");
        if ("none".equalsIgnoreCase(soundId)) return;

        float pitch = 1.0f;
        String pitchStr = values.attr("data-sound-pitch");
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

        if (enableDefaultUiSounds) {
            HtmlNode n = hit.node();
            ElementDefinition def = n != null ? n.definition() : StandardElements.GENERIC;
            boolean isInteractive = def.role() == ElementRole.BUTTON || def.checkable() || def.role() == ElementRole.SELECT
                    || values.has("onclick");
            if (isInteractive) {
                float p = pitch;
                playUiSound(() -> SoundEvents.UI_BUTTON_CLICK.value(), p);
            }
        }
    }

    /** 音は Minecraft のスレッドで鳴らす（M3f-9b。クライアントが無い環境では鳴らさない）。 */
    private static void playUiSound(java.util.function.Supplier<SoundEvent> sound, float pitch) {
        ClientLogicThreads.toGame(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) mc.getSoundManager().play(SimpleSoundInstance.forUI(sound.get(), pitch));
        });
    }

    private static boolean checkDistanceInfo(Minecraft mc, RouterDistanceInfo info) {
        if (info == null) return true;
        if (info.maxDistSqr() == Double.MAX_VALUE) return true;
        boolean isSameDim = mc.level.dimension().location().toString().equals(info.dimension());
        if (!isSameDim) return false;
        return mc.player.blockPosition().distSqr(BlockPos.of(info.posLong())) <= info.maxDistSqr();
    }

    public static boolean isItemInRange(Minecraft mc, ItemStack stack) {
        return itemRangeValidator != null ? itemRangeValidator.test(mc, stack) : defaultIsItemInRange(mc, stack);
    }

    public static boolean defaultIsItemInRange(Minecraft mc, ItemStack stack) {
        if (mc.player == null || mc.level == null) return false;
        CustomData customData = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        CompoundTag tag = customData.copyTag();
        if (!tag.contains("RouterPos")) return true;

        double maxDist = tag.getDouble("RouterRange");
        RouterDistanceInfo info = new RouterDistanceInfo(
                tag.getLong("RouterPos"),
                tag.getString("RouterDim"),
                maxDist == Double.MAX_VALUE ? Double.MAX_VALUE : maxDist * maxDist
        );
        return checkDistanceInfo(mc, info);
    }

    /** ホバー中の節の ID。ホバーの持ち主は {@link com.nishiyu.enderframelib.core.dom.InteractionState}。 */
    public static String getHoveredId(String sessionId) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        return session != null && session.frame() != null ? session.frame().hoveredId() : ""; // 確定したフレームのホバー（M3f-9b）
    }

    // 世界の面・見えない入力の画面の入力の口（M3f-9b。決定 CE ②）: 振り分けはセッションの論理のスレッドで動かし、答えを返す口は論理の
    // スレッドがすぐ答えられなければ確定したフレームから答える

    public static void setDraggingId(String sessionId, String draggingId) {
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        s.onLogic(() -> s.input().setDraggingId(draggingId));
    }

    public static void forwardDeclared(String sessionId, HtmlNode node, Event event, EventForwardDeclaration declaration) {
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        s.onLogic(() -> s.input().forwardDeclared(node, event, declaration));
    }

    public static void runInlineAction(String sessionId, HtmlNode node, Event event, String action) {
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        s.onLogic(() -> s.input().runInlineAction(node, event, action));
    }

    public static void ensureSynced(String sessionId) {
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        session.post(session::requestSyncIfEmpty); // 文書の有無は論理のスレッドで見る（M3f-9b）
    }

    public static void syncServerValueOverride(String sessionId, String elementId, String newValue) {
        if (sessionId == null || elementId == null) return;
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        s.onLogic(() -> s.input().syncServerValueOverride(elementId, newValue));
    }

    public static String getSessionIdFromItem(ItemStack stack) {
        return itemSessionIdExtractor != null ? itemSessionIdExtractor.apply(stack) : defaultGetSessionIdFromItem(stack);
    }

    public static String defaultGetSessionIdFromItem(ItemStack stack) {
        CustomData customData = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        CompoundTag tag = customData.copyTag();
        if (tag.contains("SessionId")) return tag.getString("SessionId");
        if (tag.contains("IPAddress")) {
            String ip = tag.getString("IPAddress");
            String networkId = tag.contains("NetworkId") ? tag.getUUID("NetworkId").toString() : "global";
            return networkId + ":" + ip;
        }
        return null;
    }

    public static String handleHover(String sessionId, double pixelX, double pixelY) {
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        return s.answer(() -> s.input().hover(pixelX, pixelY), () -> s.frame() != null ? s.frame().hoveredId() : "");
    }

    private static void cycleSelectOption(String sessionId, String baseId) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode selectNode = session != null ? session.view().findNode(baseId) : null;
        if (selectNode == null) return;

        List<String> values = new ArrayList<>();
        for (HtmlNode child : selectNode.children()) {
            if ("option".equalsIgnoreCase(child.tag)) {
                values.add(child.getAttributeOr("value", child.getTextContent().trim()));
            }
        }
        if (values.isEmpty()) return;

        String current = selectNode.getAttributeOr("value", values.getFirst());
        int currentIdx = values.indexOf(current);
        int nextIdx = (currentIdx + 1) % values.size();
        String nextVal = values.get(nextIdx);

        submitInput(sessionId, baseId, nextVal);
        SessionContext updated = ClientWebManager.getSession(sessionId);
        if (updated != null) updated.view().edits().attribute(baseId, "value", nextVal, false);
    }

    public static SceneHit handleClick(String sessionId, double pixelX, double pixelY) {
        return handleClick(sessionId, pixelX, pixelY, 0);
    }

    public static void dispatchPress(String sessionId, HtmlNode target, double x, double y, int hostButton) {
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        s.onLogic(() -> s.input().dispatchPress(target, x, y, hostButton));
    }

    public static SceneHit handleClick(String sessionId, double pixelX, double pixelY, int button) {
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        boolean noScreen = noScreenOpen(); // Minecraft の状態は呼び手のスレッドで読んで渡す
        return session.answer(() -> {
            SessionInput.PressResult result = session.input().press(pixelX, pixelY, button, SessionInput.Host.NONE);
            if (result == null) return null;
            if (!result.consumed() && result.hit() != null && result.hit().node() != null
                    && result.hit().node().is(com.nishiyu.enderframelib.core.dom.element.ElementRole.SELECT) && noScreen) {
                cycleSelectOption(sessionId, result.hit().baseId());
            }
            return result.hit();
        }, () -> session.frame() != null ? session.frame().hit(pixelX, pixelY) : null);
    }

    private static boolean noScreenOpen() {
        try {
            return Minecraft.getInstance().screen == null;
        } catch (Throwable headless) {
            return true;
        }
    }

    public static void beginDrag(String sessionId, double pixelX, double pixelY) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return;
        session.onLogic(() -> session.input().beginDrag(pixelX, pixelY));
    }

    public static boolean handleDrag(String sessionId, double pixelX, double pixelY) {
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        return s.answer(() -> s.input().drag(pixelX, pixelY), () -> false);
    }

    public static void handleRelease(String sessionId) {
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        s.onLogic(() -> {
            InputSessionState state = s.view().inputState();
            s.input().release(state.hoverX, state.hoverY, state.pressedButton, true, SessionInput.ClickSink.NONE);
        });
    }

    public static void handleRelease(String sessionId, double pixelX, double pixelY, int hostButton, boolean synthesizeClick) {
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        s.onLogic(() -> s.input().release(pixelX, pixelY, hostButton, synthesizeClick, SessionInput.ClickSink.NONE));
    }

    public static boolean handleScroll(String sessionId, double pixelX, double pixelY, double deltaX, double deltaY) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return false;
        return session.answer(() -> {
                    session.input().scrolling().wheelStep(com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig.scrollSensitivity);
                    return session.input().scroll(pixelX, pixelY, deltaX, deltaY, false, false, false, SessionInput.Host.NONE);
                },
                () -> session.frame() != null && session.frame().hit(pixelX, pixelY) != null);
    }

    public static void updateInputLocally(String sessionId, String elementId, String text) {
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        s.onLogic(() -> s.input().updateInputLocally(elementId, text));
    }

    public static boolean beginTextEdit(String sessionId, String elementId, String data, String inputType) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return true;
        return session.answer(() -> session.input().beginTextEdit(elementId, data, inputType), () -> true);
    }

    public static void commitTextEdit(String sessionId, String elementId, String newValue, String data, String inputType) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return;
        session.onLogic(() -> session.input().commitTextEdit(elementId, newValue, data, inputType));
    }

    public static void submitInput(String sessionId, String elementId, String text) {
        if (elementId == null || elementId.isEmpty()) return;
        SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
        s.onLogic(() -> s.input().submitInput(elementId, text));
    }
}
