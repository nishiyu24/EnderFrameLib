package com.nishiyu.enderframelib.devtools;

import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.loader.Loader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * ページを作る人のツール（EF13-7）。本体とは別の JAR で、プレイヤーは入れない。いつも同じ版の本体と組で動くので（違う版は、起動のときにローダーが理由を出して
 * 断る）、本体の内部の型を使ってよい。本体はこの MOD を知らず、ツールの口（{@code META-INF/services}）で見つける。
 */
public final class DevTools {
    public static final String MODID = "enderframelib_devtools";
    public static final Logger LOGGER = LoggerFactory.getLogger(DevTools.class);

    private DevTools() {}

    /** ツールのキーが効くか: MOD の開発の起動ならいつも、ほかの起動では、設定の「開発者モード」を入れている間だけ。 */
    public static boolean active() { return Loader.development() || EnderFrameBuiltInConfig.CURRENT.developerMode; }
}
