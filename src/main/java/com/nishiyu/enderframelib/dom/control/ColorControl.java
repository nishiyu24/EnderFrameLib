package com.nishiyu.enderframelib.dom.control;

import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.dom.control.ControlPage.Drag;
import com.nishiyu.enderframelib.dom.control.ControlPage.Use;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.EventInit;
import io.github.bulixengine.web.EventTarget;
import io.github.bulixengine.web.HTMLElement;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.KeyboardEvent;
import io.github.bulixengine.web.MouseEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * 色の選択。{@code <input type="color">} の下に、鮮やかさと明るさの面・色合いの帯・16 進の欄・Minecraft の染料の 16 色を出す。選ぶたびに欄へ入れて
 * {@code input} を、閉じたときに {@code change} を送る（ブラウザと同じ）。見た目は {@code css/minecraft.css} の {@code .mc-color-…}。
 */
final class ColorControl {
    /** 染料の名前（{@code color.minecraft.…}）と色。 */
    private static final List<Map.Entry<String, String>> DYES = List.of(
            Map.entry("white", "#f9fffe"), Map.entry("light_gray", "#9d9d97"), Map.entry("gray", "#474f52"), Map.entry("black", "#1d1d21"),
            Map.entry("brown", "#835432"), Map.entry("red", "#b02e26"), Map.entry("orange", "#f9801d"), Map.entry("yellow", "#fed83d"),
            Map.entry("lime", "#80c71f"), Map.entry("green", "#5e7c16"), Map.entry("cyan", "#169c9c"), Map.entry("light_blue", "#3ab3da"),
            Map.entry("blue", "#3c44aa"), Map.entry("purple", "#8932b8"), Map.entry("magenta", "#c74ebd"), Map.entry("pink", "#f38baa"));
    /** 染料を並べる列の数。 */
    private static final int COLUMNS = 8;
    /** 窓の中の出来事を、ページの受け手（{@code <body onclick>} など）へ渡さない。 */
    private static final List<String> OWN_EVENTS = List.of("click", "dblclick", "auxclick", "contextmenu", "mousedown", "mouseup", "pointerdown", "pointerup", "keydown", "keyup", "input", "change", "wheel");
    private static final double GAP = 4;

    private final ControlPage page;
    /** 翻訳の鍵から、今の言語の文。 */
    private final UnaryOperator<String> words;
    private @Nullable HTMLInputElement field;
    private @Nullable HTMLElement panel;
    private Element area, hue;
    private HTMLInputElement hex;
    private PickedColor color = new PickedColor(0, 0, 0);
    /** 開いたときの欄の値。 */
    private String start = "";

    ColorControl(ControlPage page, UnaryOperator<String> words) {
        this.page = page;
        this.words = words;
    }

    void prepare() {
        if (field != null && (!field.isConnected() || !ControlPage.isOpen(panel))) close(false);
    }

    private @Nullable HTMLInputElement field(@Nullable EventTarget target) {
        Use use = page.use(PageControl.Kind.COLOR_PICKER, target);
        return use != null && use.element() instanceof HTMLInputElement in && "color".equals(in.getType()) && !in.isDisabled() ? in : null;
    }

    boolean isOpen() { return panel != null; }

    boolean isField(Element el) { return field(el) != null; }

    boolean isSlider(Element el) { return panel != null && (el == area || el == hue); }

    /** 欄をクリックした。開いていれば閉じる。 */
    boolean clicked(@Nullable EventTarget target) {
        HTMLInputElement at = field(target);
        if (at == null) return false;
        if (at == field) close(true);
        else open(at);
        return true;
    }

    private void open(HTMLInputElement at) {
        close(false);
        field = at;
        start = at.getValue();
        PickedColor now = PickedColor.parse(start);
        color = now != null ? now : new PickedColor(0, 0, 0);
        panel = (HTMLElement) page.doc.createElement("div");
        panel.setClassName("mc-color-picker");
        panel.setAttribute("popover", "manual");
        panel.setAttribute("role", "dialog");
        panel.setAttribute("aria-label", words.apply("enderframelib.color.title"));
        area = slider("mc-color-area", "enderframelib.color.shade");
        hue = slider("mc-color-hue", "enderframelib.color.hue");
        hue.setAttribute("aria-valuemin", "0");
        hue.setAttribute("aria-valuemax", "360");
        hex = (HTMLInputElement) page.doc.createElement("input");
        hex.setClassName("mc-color-hex");
        hex.setAttribute("type", "text");
        hex.setAttribute("maxlength", "7");
        hex.setAttribute("spellcheck", "false");
        hex.setAttribute("aria-label", words.apply("enderframelib.color.hex"));
        panel.append(area, hue, hex, dyes());
        for (String type : OWN_EVENTS) panel.addEventListener(type, Event::stopPropagation);
        panel.addEventListener("input", e -> typed());
        page.doc.getBody().append(panel);
        draw(true);
        page.openBeside(panel, at, GAP);
        area.focus();
    }

    private Element slider(String className, String label) {
        Element slider = page.doc.createElement("div"), knob = page.doc.createElement("div");
        slider.setClassName(className);
        slider.setAttribute("role", "slider");
        slider.setAttribute("tabindex", "0");
        slider.setAttribute("aria-label", words.apply(label));
        knob.setClassName("mc-color-knob");
        slider.append(knob);
        return slider;
    }

    private Element dyes() {
        Element box = page.doc.createElement("div");
        box.setClassName("mc-color-dyes");
        for (Map.Entry<String, String> dye : DYES) {
            Element button = page.doc.createElement("button");
            button.setAttribute("type", "button");
            button.setAttribute("value", dye.getValue());
            button.setAttribute("aria-label", words.apply("color.minecraft." + dye.getKey()));
            ControlPage.style(button, "background-color", dye.getValue());
            button.addEventListener("click", e -> pick(PickedColor.parse(dye.getValue()), true));
            box.append(button);
        }
        return box;
    }

    /** 今の色を、窓に出す。{@code text} なら、16 進の欄にも（打っている途中は、打った字のまま）。 */
    private void draw(boolean text) {
        ControlPage.style(area, "background-color", color.pure());
        knob(area, color.saturation(), 1 - color.brightness());
        knob(hue, color.hue() / 360, 0.5);
        area.setAttribute("aria-valuetext", String.format(words.apply("enderframelib.color.shade.value"), Math.round(color.saturation() * 100), Math.round(color.brightness() * 100)));
        hue.setAttribute("aria-valuenow", String.valueOf(Math.round(color.hue())));
        if (text) hex.setValue(color.hex());
        for (Element dye : ControlPage.list(panel.querySelectorAll("button"))) dye.setAttribute("aria-pressed", String.valueOf(color.hex().equals(dye.getAttribute("value"))));
    }

    private static void knob(Element slider, double x, double y) {
        Element knob = slider.getFirstElementChild();
        ControlPage.style(knob, "left", x * 100 + "%");
        ControlPage.style(knob, "top", y * 100 + "%");
    }

    private void pick(PickedColor next, boolean text) {
        color = color.become(next);
        draw(text);
        if (color.hex().equals(field.getValue())) return;
        field.setValue(color.hex());
        tell("input");
    }

    private void typed() {
        PickedColor read = PickedColor.parse(hex.getValue());
        if (read != null) pick(read, false);
    }

    private void tell(String type) { field.dispatchEvent(page.window.newEvent(type, new EventInit().setBubbles(true))); }

    /** 面か帯を押した: 離すまで、ポインターの所の色にする。 */
    @Nullable Drag pressed(MouseEvent e) {
        Element at = panel != null && e.getButton() == 0 ? ControlPage.element(e.getTarget()) : null;
        Drag drag = at == null ? null : area.contains(at) ? (x, y) -> shade(area.getBoundingClientRect(), x, y) : hue.contains(at) ? (x, y) -> tint(hue.getBoundingClientRect(), x) : null;
        if (drag != null) drag.to(e.getClientX(), e.getClientY());
        return drag == null ? null : (x, y) -> { if (panel != null) drag.to(x, y); };
    }

    private void shade(DOMRect r, double x, double y) { pick(color.with((x - r.getLeft()) / r.getWidth(), 1 - (y - r.getTop()) / r.getHeight()), true); }

    private void tint(DOMRect r, double x) { pick(color.withHue((x - r.getLeft()) / r.getWidth() * 360), true); }

    /** キーを使ったか。 */
    boolean key(KeyboardEvent e) {
        String key = e.getKey();
        Element at = ControlPage.element(e.getTarget());
        if (panel == null) return ("Enter".equals(key) || " ".equals(key)) && clicked(at);
        if ("Escape".equals(key) || "Enter".equals(key) && !isDye(at)) {
            close(true);
            return true;
        }
        if (!panel.contains(at)) return false;
        if ("Tab".equals(key)) return turn(at, e.isShiftKey() ? -1 : 1);
        int dx = switch (key) { case "ArrowLeft" -> -1; case "ArrowRight" -> 1; default -> 0; }, dy = switch (key) { case "ArrowUp" -> -1; case "ArrowDown" -> 1; default -> 0; };
        if (dx == 0 && dy == 0 || at == hex) return false;
        int by = e.isShiftKey() ? 10 : 1;
        if (at == area) pick(color.with(color.saturation() + dx * by / 100.0, color.brightness() - dy * by / 100.0), true);
        else if (at == hue) pick(color.withHue(color.hue() + (dx - dy) * by), true);
        else if (isDye(at)) {
            List<Element> dyes = ControlPage.list(panel.querySelectorAll("button"));
            int to = dyes.indexOf(at) + dx + dy * COLUMNS;
            if (to >= 0 && to < dyes.size()) dyes.get(to).focus();
        }
        return true;
    }

    private static boolean isDye(@Nullable Element el) { return el != null && el.getParentElement() != null && "mc-color-dyes".equals(el.getParentElement().getClassName()); }

    /** Tab は、窓の中だけを回る（面 → 帯 → 16 進 → 染料）。 */
    private boolean turn(Element at, int by) {
        List<Element> dyes = ControlPage.list(panel.querySelectorAll("button"));
        List<Element> stops = List.of(area, hue, hex, dyes.getFirst());
        stops.get(Math.floorMod((isDye(at) ? 3 : stops.indexOf(at)) + by, stops.size())).focus();
        return true;
    }

    /** {@code target} を押したか、そこへフォーカスが移った: 窓の外なら閉じる。欄そのものなら、この後のクリックが閉じる。 */
    void left(@Nullable EventTarget target) { if (panel != null && !ControlPage.inside(panel, target) && !ControlPage.inside(field, target)) close(false); }

    void close(boolean giveBack) {
        HTMLElement old = panel;
        if (old == null) return;
        panel = null;
        boolean had = old.contains(page.doc.getActiveElement()) || page.doc.getActiveElement() == page.doc.getBody();
        page.close(old);
        old.remove();
        if (giveBack && had && field.isConnected()) field.focus();
        boolean changed = field.isConnected() && !field.getValue().equals(start);
        if (changed) tell("change");
        field = null;
    }
}
