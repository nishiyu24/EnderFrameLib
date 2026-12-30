package com.nishiyu.enderframelib.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.nishiyu.enderframelib.loader.SettingsFile.Values;

/** 試験の間だけ、サーバーの設定を替える。 */
public final class TestServerSettings {
    private TestServerSettings() {}

    /** 設定ファイルに {@code toml} と書いてあることにする（NeoForge と同じく、抜けた項目と範囲の外の値を直してから読む）。直した後の中身を返す。 */
    public static CommentedConfig write(String toml) {
        CommentedConfig file = TomlFormat.instance().createParser().parse(toml);
        ServerSettings.FILE.spec().correct(file);
        ServerSettings.use(new Values(file));
        return file;
    }

    public static void defaults() {
        ServerSettings.use(Values.NORMAL);
    }
}
