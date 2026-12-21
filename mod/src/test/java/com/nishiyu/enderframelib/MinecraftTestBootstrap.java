package com.nishiyu.enderframelib;

import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * テスト JVM の最初で Minecraft のレジストリ（{@link Bootstrap#bootStrap()}）を一度だけ初期化する JUnit 拡張。
 * 実行順序によっては {@code BuiltInRegistries} がブートストラップ前に触られて以後のテストが壊れるのを防ぐ。
 */
public final class MinecraftTestBootstrap implements BeforeAllCallback {
    private static final AtomicBoolean BOOTSTRAPPED = new AtomicBoolean();

    @Override
    public void beforeAll(ExtensionContext context) {
        if (BOOTSTRAPPED.compareAndSet(false, true)) {
            try {
                SharedConstants.tryDetectVersion();
                Bootstrap.bootStrap();
            } catch (Throwable ignored) {
            }
        }
    }
}
