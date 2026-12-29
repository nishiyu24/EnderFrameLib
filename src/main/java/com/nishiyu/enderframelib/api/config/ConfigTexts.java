package com.nishiyu.enderframelib.api.config;

import org.jetbrains.annotations.ApiStatus;

import java.util.Locale;
import java.util.function.BinaryOperator;

/**
 * 設定の画面に出す文（EF5-6）。MOD {@code modId} の言語ファイルにある文を使い（鍵の決まりは {@link EnderConfig}）、無ければ注釈の文を使う。
 * 設定ファイルに書く名前（項目・区分・選ぶ値）は、言語で変わらない。
 *
 * @param language 鍵と、鍵が無いときの文から、今の言語の文を引く口
 */
@ApiStatus.Internal
public record ConfigTexts(String modId, BinaryOperator<String> language) {

    private String own(String key, String fallback) {
        return language.apply(modId + ".configuration." + key, fallback);
    }

    /** どの MOD の設定の画面にも出る文（この MOD の言語ファイル）。 */
    public String common(String key) {
        String full = "enderframelib.config." + key;
        return language.apply(full, full);
    }

    public String title(EnderConfigManager.RegisteredConfig config) {
        String written = config.configMeta != null ? config.configMeta.title() : "";
        return own("title", written.isEmpty() ? modId : written);
    }

    public String category(String category) {
        return own("category." + category.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_"), category);
    }

    public String label(EnderConfigManager.FieldSpec spec) {
        return own(spec.key(), spec.label());
    }

    public String tooltip(EnderConfigManager.FieldSpec spec) {
        return own(spec.key() + ".tooltip", spec.description());
    }

    /** 選ぶ設定の値 {@code value}（設定ファイルに書く名前）を、画面に出す文。 */
    public String option(EnderConfigManager.FieldSpec spec, String value) {
        return own(spec.key() + "." + value, value);
    }

    /** 文 {@code text} を HTML の中（属性の値も）に書く形。 */
    public static String html(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** 検索の文に、画面に出ている文か、設定ファイルの名前が合うか（空なら全て合う）。 */
    public boolean matches(EnderConfigManager.FieldSpec spec, String filter) {
        String wanted = filter != null ? filter.trim().toLowerCase(Locale.ROOT) : "";
        if (wanted.isEmpty()) return true;
        for (String text : new String[] {label(spec), tooltip(spec), category(spec.category()), spec.key(), spec.label(), spec.category()}) {
            if (text.toLowerCase(Locale.ROOT).contains(wanted)) return true;
        }
        return false;
    }
}
