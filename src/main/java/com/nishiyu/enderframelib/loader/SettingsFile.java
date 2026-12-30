package com.nishiyu.enderframelib.loader;

import com.electronwill.nightconfig.core.Config;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import org.jetbrains.annotations.Nullable;

/**
 * 人が書く設定ファイルの形（{@code config/} の TOML）。項目の説明・既定・範囲は、ファイルの中にも書かれる。範囲の外の値は、端の値に直して
 * ファイルに書き戻される。
 */
public final class SettingsFile {
    /** 読んだ値。ファイルが無ければ、全て既定。 */
    public record Values(@Nullable Config file) {
        public static final Values NORMAL = new Values(null);
    }

    /** ファイルの 1 つの項目。 */
    public static final class Setting<T> {
        private final ConfigValue<T> at;

        private Setting(ConfigValue<T> at) { this.at = at; }

        public T in(Values values) {
            return values.file() != null ? at.getRaw(values.file(), at.getPath(), at::getDefault) : at.getDefault();
        }
    }

    private final String name;
    private final ModConfigSpec.Builder items = new ModConfigSpec.Builder();
    private @Nullable ModConfigSpec spec;

    public SettingsFile(String name) { this.name = name; }

    /** @param path {@code 区分.項目} */
    public Setting<Integer> number(String path, int normal, int min, int max, String comment) {
        return new Setting<>(items.comment(comment).defineInRange(path, normal, min, max));
    }

    /** @param path {@code 区分.項目} */
    public Setting<Boolean> flag(String path, boolean normal, String comment) {
        return new Setting<>(items.comment(comment).define(path, normal));
    }

    public String name() { return name; }

    /** 決めた項目の全て（{@code loader} と試験だけで使う。初めに呼んだ後は、項目を足せない）。 */
    public ModConfigSpec spec() {
        if (spec == null) spec = items.build();
        return spec;
    }
}
