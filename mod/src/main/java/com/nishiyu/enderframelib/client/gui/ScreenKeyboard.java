package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.core.dom.element.ControlKind;
import com.nishiyu.enderframelib.core.dom.element.ElementRole;
import com.nishiyu.enderframelib.core.dom.element.ElementDefinition;
import com.nishiyu.enderframelib.core.paint.scene.SceneHit;
import com.nishiyu.enderframelib.core.paint.scene.SceneLocation;
import com.nishiyu.enderframelib.api.event.UIEvents;
import com.nishiyu.enderframelib.client.ClientDomEventDispatcher;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.common.TextEditController;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.text.model.TextSelection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * Minecraft の画面のキーボードの振り分け（M4-6b で {@link EnderScreenDelegate} から分けた）。編集・一覧・フォーカスは :core の部品
 * （{@code TextEditController}・{@code SelectController}・{@code InputFocus}。窓のホストの {@code InputRouter} と同じもの）を使い、ここは
 * Minecraft の画面の作法の既定動作だけを持つ: Esc で編集を抜ける・textarea の Tab と字下げを引き継ぐ改行・インベントリーのキーを通す・
 * range のつまみを十字キーで動かす・選択した文字の Ctrl+C・フォーカス中の要素の Enter / Space のクリック。
 */
final class ScreenKeyboard {
    private final EnderScreenDelegate d;

    ScreenKeyboard(EnderScreenDelegate d) {
        this.d = d;
    }

    boolean handleCharTyped(char codePoint, int modifiers, BiConsumer<String, String> onInputChanged) {
        HtmlNode field = d.activeField();
        if (field == null || codePoint < 0x20 || codePoint == 0x7F) return false;
        if (d.edit().typeCodePoint(field, codePoint)) d.notifyEdited(field, onInputChanged);
        return true; // 編集中の文字は止められても画面のショートカットへ流さない
    }

    /**
     * 修飾キー（GLFW）に、Minecraft が押していると知っている修飾キーを足す（Minecraft のスレッドで読んで、論理のスレッドの振り分けへ渡す。
     * 振り分けの中では渡された修飾キーだけを見る。M3f-9b）。
     */
    static int hostModifiers(int modifiers) {
        int mods = modifiers;
        if (safeHasControlDown()) mods |= GLFW.GLFW_MOD_CONTROL;
        if (safeHasShiftDown()) mods |= GLFW.GLFW_MOD_SHIFT;
        if (safeHasAltDown()) mods |= GLFW.GLFW_MOD_ALT;
        return mods;
    }

    enum KeyboardMode {
        TEXTAREA_EDITING, SINGLE_LINE_INPUT, NAVIGATION
    }

    KeyboardMode keyboardMode() {
        SessionContext session = ClientWebManager.getSession(d.sessionId());
        boolean hasActiveInput = session != null && !session.input().activeInputId().isEmpty();
        if (!hasActiveInput) return KeyboardMode.NAVIGATION;
        HtmlNode field = d.activeField();
        return field != null && field.is(com.nishiyu.enderframelib.core.dom.element.ElementRole.TEXTAREA) ? KeyboardMode.TEXTAREA_EDITING : KeyboardMode.SINGLE_LINE_INPUT;
    }


    static boolean safeHasControlDown() {
        try {
            return Screen.hasControlDown();
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean safeHasShiftDown() {
        try {
            return Screen.hasShiftDown();
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean safeHasAltDown() {
        try {
            return Screen.hasAltDown();
        } catch (Throwable t) {
            return false;
        }
    }

    private HtmlNode keyboardEventTarget() {
        SessionContext session = ClientWebManager.getSession(d.sessionId());
        HtmlNode target = d.inputFocus().focused();
        return target != null ? target : (session != null ? session.view().rootNode() : null);
    }

    private UIEvents.Keyboard dispatchKeyEvent(String type, int keyCode, int modifiers) {
        HtmlNode target = keyboardEventTarget();
        if (target == null) return null;
        boolean ctrl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
        boolean alt = (modifiers & GLFW.GLFW_MOD_ALT) != 0;
        boolean meta = (modifiers & GLFW.GLFW_MOD_SUPER) != 0;
        return ClientWebManager.getOrCreateSession(d.sessionId()).input()
                .keyEvent(type, target, keyCode, ctrl, shift, alt, meta);
    }

    boolean handleKeyReleased(int keyCode, int modifiers) {
        UIEvents.Keyboard keyUp = dispatchKeyEvent("keyup", keyCode, modifiers);
        return keyUp != null && keyUp.isDefaultPrevented();
    }

    /** {@code inventoryKey}: インベントリーのキーか（Minecraft のスレッドで設定を読んで渡す）。{@code modifiers} は {@link #hostModifiers} を足した値。 */
    boolean handleKeyPressed(Screen screen, Font font, int keyCode, boolean inventoryKey, int modifiers,
                                    boolean blockInventoryKey,
                                    BiConsumer<String, String> onInputChanged,
                                    BiConsumer<String, String> onInputSubmitted,
                                    ClientDomEventDispatcher.TriActionCallback onWebAction) {
        if (d.inputFocus().key(keyCode, modifiers, true)) return true; // 捕捉している受け手が先（Esc は捕捉を放す。P6c の口）
        if (d.select().isOpen() && d.select().key(keyCode, (owner, value) -> d.notifyChosen(owner.key(), value, onInputChanged))) {
            return true; // Tab は一覧を閉じるだけで、続けてフォーカスを移す
        }

        SessionContext session = ClientWebManager.getSession(d.sessionId());
        UIEvents.Keyboard keyDown = dispatchKeyEvent("keydown", keyCode, modifiers);
        if (keyDown != null && keyDown.isDefaultPrevented()) {
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_TAB && keyboardMode() != KeyboardMode.TEXTAREA_EDITING) {
            boolean reverse = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
            HtmlNode to = d.inputFocus().next(reverse ? -1 : 1);
            if (to != null) applyFocus(screen, to);
            return to != null;
        }

        switch (keyboardMode()) {
            case TEXTAREA_EDITING -> {
                HtmlNode field = d.activeField();
                int mods = modifiers;
                boolean plain = (mods & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER)) == 0;
                if (keyCode == GLFW.GLFW_KEY_ESCAPE) { // Minecraft の作法: Esc で編集を抜ける（値は打つたびに入っている）
                    if (session != null) session.input().setActiveInputId("");
                    d.edit().release();
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_SPACE) return true; // 空白は文字の入力で入る
                boolean changed;
                if (plain && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) { // 改行と字下げを引き継ぐ
                    String text = TextEditController.valueOf(field);
                    int caret = d.edit().state(field).caret;
                    int lineStart = text.lastIndexOf('\n', Math.max(0, caret - 1)) + 1;
                    int indent = 0;
                    while (lineStart + indent < caret && text.charAt(lineStart + indent) == ' ') indent++;
                    changed = d.edit().type(field, "\n" + " ".repeat(indent));
                } else if (plain && keyCode == GLFW.GLFW_KEY_TAB) {
                    changed = d.edit().type(field, "  ");
                } else if (d.edit().key(field, keyCode, mods)) {
                    changed = true;
                } else {
                    if (inventoryKey) return true;
                    break;
                }
                if (changed) d.notifyEdited(field, onInputChanged);
                return true;
            }
            case SINGLE_LINE_INPUT -> {
                HtmlNode field = d.activeField();
                String baseId = session != null ? session.input().activeInputBaseId() : "";
                if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                    d.unfocusWebInput();
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    String val = field != null ? TextEditController.valueOf(field) : "";
                    ClientWebManager.getOrCreateSession(d.sessionId()).input().submitInput(baseId, val);
                    if (onInputSubmitted != null) onInputSubmitted.accept(baseId, val);
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_SPACE) return true; // 空白は文字の入力で入る
                if (field != null && d.edit().key(field, keyCode, modifiers)) {
                    d.notifyEdited(field, onInputChanged);
                    return true;
                }
                if (inventoryKey) return true;
            }
            case NAVIGATION -> { }
        }

        if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN || keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
            HtmlNode node = d.inputFocus().focused();
            if (node != null && node.definition().control() == ControlKind.RANGE) {
                int dir = (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_RIGHT) ? 1 : -1;
                return adjustFocusedRangeSlider(node.key(), dir, onInputChanged);
            }
            HtmlNode to = d.inputFocus().spatial(keyCode);
            if (to != null) applyFocus(screen, to);
            return to != null;
        }

        if (keyCode == GLFW.GLFW_KEY_C && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            TextSelection sel = session != null ? session.input().textSelection() : null;
            if (sel != null && !sel.isEmpty()) {
                String text = sel.selectedText(); // クリップボードは Minecraft のスレッドで（GLFW。M3f-9b）
                com.nishiyu.enderframelib.client.ClientLogicThreads.toGame(() -> Minecraft.getInstance().keyboardHandler.setClipboard(text));
                return true;
            }
        }

        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_SPACE) {
            HtmlNode node = d.inputFocus().focused();
            if (node != null) return dispatchActivateToNode(node, onInputChanged, onWebAction);
        }

        return false;
    }

    static boolean isInventoryKey(int keyCode, int scanCode) {
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.options != null && mc.options.keyInventory != null && mc.options.keyInventory.matches(keyCode, scanCode);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean dispatchActivateToNode(HtmlNode node,
                                           BiConsumer<String, String> onInputChanged,
                                           ClientDomEventDispatcher.TriActionCallback onWebAction) {
        SessionContext session = ClientWebManager.getSession(d.sessionId());
        SceneLocation loc = session != null && node != null ? session.view().locate(node) : null;
        SceneHit hit = loc != null ? new SceneHit(loc.layer(), 0, 0, null, loc.x(), loc.y(), null) : null;
        if (hit != null) {
            ClientScreenInteractionManager.playElementSound(hit);
        }
        ScreenPointer.GuiClickSink sink = d.clickSink(onInputChanged, onWebAction);
        ClientWebManager.getOrCreateSession(d.sessionId()).input().dispatchClick(node, 0, 0, 0, hit, sink);
        return sink.invoked();
    }

    /** キーボードでフォーカスを移した先が文字の欄なら編集を始める（それ以外はフォーカスだけ）。 */
    private void applyFocus(Screen screen, HtmlNode node) {
        d.unfocusWebInput();
        String baseId = node.key();
        d.setFocusedDomElement(baseId, true);

        ControlKind control = node.definition().control();
        // 文字を打ち込む input（チェック類・range・色の入力でない input。要素の定義。M9-3C）
        boolean typed = control == ControlKind.TEXT || control == ControlKind.HIDDEN
                || control == ControlKind.OTHER;
        if (typed && screen != null) {
            SessionContext session = ClientWebManager.getSession(d.sessionId());
            HtmlNode vNode = session != null ? session.view().findNode(baseId) : null;
            String val = (vNode != null) ? vNode.getAttributeOr("value", "") : "";
            d.focusWebInput(screen, baseId, val);
            ClientWebManager.getOrCreateSession(d.sessionId()).view().edits().focus(baseId, true);
        }
    }

    private boolean adjustFocusedRangeSlider(String focusedId, int dir, BiConsumer<String, String> onInputChanged) {
        SessionContext session = ClientWebManager.getSession(d.sessionId());
        HtmlNode node = session != null ? session.view().findNode(focusedId) : null;
        if (node == null || node.definition().role() != ElementRole.INPUT) return false;

        double min = 0, max = 100, step = 1, cur = 50;
        try { min = Double.parseDouble(node.getAttributeOr("min", "0")); } catch (Exception ignored) {}
        try { max = Double.parseDouble(node.getAttributeOr("max", "100")); } catch (Exception ignored) {}
        try { step = Double.parseDouble(node.getAttributeOr("step", String.valueOf((max - min) / 20.0))); } catch (Exception ignored) {}
        try { cur = Double.parseDouble(node.getAttributeOr("value", String.valueOf(min))); } catch (Exception ignored) {}
        if (step <= 0) step = 1;

        double next = Math.clamp(cur + dir * step, min, max);
        String formatted = (step == Math.floor(step) && min == Math.floor(min))
                ? String.valueOf(Math.round(next))
                : String.format(Locale.ROOT, "%.2f", next);

        session.view().edits().attribute(focusedId, "value", formatted, false);
        if (d.state() != null) d.state().notifyElementModelChanged(focusedId, formatted);
        if (onInputChanged != null) onInputChanged.accept(focusedId, formatted);
        return true;
    }
}
