package com.nishiyu.enderframelib.devtools.page;

import io.github.bulixengine.host.KeyMods;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 名前で書いたキー 1 つ（{@code Enter}・{@code a}・{@code Ctrl+Shift+Z}）。
 *
 * @param key  DOM の {@code key}
 * @param code DOM の {@code code}
 * @param mods 一緒に押す修飾キー（{@link KeyMods} のビット）
 */
public record PageKey(String key, String code, int mods) {
    private static final Map<String, Integer> MODS = Map.of("ctrl", KeyMods.CONTROL, "shift", KeyMods.SHIFT, "alt", KeyMods.ALT, "meta", KeyMods.META);
    /** {@code key} と {@code code} が同じ名前のキー。 */
    private static final List<String> NAMED = List.of("Enter", "Escape", "Tab", "Backspace", "Delete", "Insert", "Home", "End", "PageUp", "PageDown",
            "ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12");

    /** {@code written} を読む。知らない名前なら {@link IllegalArgumentException}。 */
    public static PageKey of(String written) {
        String[] parts = written.strip().split("\\+");
        int mods = 0;
        for (int i = 0; i < parts.length - 1; i++) {
            Integer mod = MODS.get(parts[i].strip().toLowerCase(Locale.ROOT));
            if (mod == null) throw new IllegalArgumentException("no such key: " + written);
            mods |= mod;
        }
        String name = parts.length == 0 ? "" : parts[parts.length - 1].strip();
        for (String each : NAMED) if (each.equalsIgnoreCase(name)) return new PageKey(each, each, mods);
        if (name.equalsIgnoreCase("Space")) return new PageKey(" ", "Space", mods);
        if (name.length() == 1) {
            char c = Character.toUpperCase(name.charAt(0));
            String shown = (mods & KeyMods.SHIFT) != 0 ? String.valueOf(c) : name.toLowerCase(Locale.ROOT);
            if (c >= 'A' && c <= 'Z') return new PageKey(shown, "Key" + c, mods);
            if (c >= '0' && c <= '9') return new PageKey(name, "Digit" + c, mods);
        }
        throw new IllegalArgumentException("no such key: " + written);
    }

    /** 押すと欄に入る文字（入らないキーなら空）。 */
    String typed() { return key.length() == 1 && (mods & ~KeyMods.SHIFT) == 0 ? key : ""; }
}
