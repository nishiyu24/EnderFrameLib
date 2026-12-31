package com.nishiyu.enderframelib;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/** 本体と DevTools の言語ファイル（試験の JVM の Minecraft は、MOD の言語ファイルを読まない）。 */
public final class LanguageFiles {
    private LanguageFiles() {}

    /** 本体の、言語 {@code code}（{@code en_us}・{@code ja_jp}）の鍵と文。 */
    public static Map<String, String> read(String code) { return read(Path.of("src/main/resources/assets/enderframelib/lang"), code); }

    /** DevTools の分。 */
    public static Map<String, String> readDevTools(String code) { return read(Path.of("src/devtools/resources/assets/enderframelib_devtools/lang"), code); }

    private static Map<String, String> read(Path folder, String code) {
        try {
            Map<String, String> out = new LinkedHashMap<>();
            JsonParser.parseString(Files.readString(folder.resolve(code + ".json"), StandardCharsets.UTF_8))
                    .getAsJsonObject().entrySet().forEach(e -> out.put(e.getKey(), e.getValue().getAsString()));
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** ゲームの言語を {@code code} にする。戻り値で元に戻す。 */
    public static Runnable use(String code) { return use(read(code)); }

    /** {@link #use} の、DevTools の分。 */
    public static Runnable useDevTools(String code) { return use(readDevTools(code)); }

    private static Runnable use(Map<String, String> own) {
        Language was = Language.getInstance();
        Function<String, String> text = key -> own.getOrDefault(key, was.getOrDefault(key));
        Language.inject(new Language() {
            @Override public String getOrDefault(String key, String fallback) { return has(key) ? text.apply(key) : fallback; }
            @Override public boolean has(String key) { return own.containsKey(key) || was.has(key); }
            @Override public boolean isDefaultRightToLeft() { return false; }
            @Override public FormattedCharSequence getVisualOrder(FormattedText t) { return was.getVisualOrder(t); }
            @Override public Map<String, String> getLanguageData() { return own; }
        });
        return () -> Language.inject(was);
    }
}
