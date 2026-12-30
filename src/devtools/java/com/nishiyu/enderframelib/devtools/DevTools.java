package com.nishiyu.enderframelib.devtools;

import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.Registration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 頁を作る人の道具（EF13-7）。本体とは別の JAR で、遊ぶ人は入れない。いつも同じ版の本体と組で動くので（違う版は、起動のときにローダーが理由を出して
 * 断る）、本体の内部の型を使ってよい。本体はこの MOD を知らず、道具の口（{@code META-INF/services}）で見つける。
 */
public final class DevTools {
    public static final String MODID = "enderframelib_devtools";
    public static final Logger LOGGER = LoggerFactory.getLogger(DevTools.class);

    private DevTools() {}

    /** ローダーがこの MOD を作るときに、1 度呼ぶ。 */
    public static void init(Registration mod) {
        LOGGER.info("EnderFrameLib DevTools Initialized.");
    }

    /** 道具のキーが効くか: MOD の開発の起動ならいつも、ほかの起動では、設定の「開発者モード」を入れている間だけ。 */
    public static boolean active() { return Loader.development() || EnderFrameBuiltInConfig.CURRENT.developerMode; }
}
