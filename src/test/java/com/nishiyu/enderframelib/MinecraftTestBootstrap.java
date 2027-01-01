package com.nishiyu.enderframelib;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * テスト JVM の最初で Minecraft のレジストリ（{@link Bootstrap#bootStrap()}）を一度だけ初期化する JUnit 拡張。
 * 実行順序によっては {@code BuiltInRegistries} がブートストラップ前に触られて以後のテストが壊れるのを防ぐ。
 *
 * <p>NeoForge は、ブロックの初期化で MOD の一覧を読む。無いと例外になり、{@code Blocks} と {@code Items} が使えなくなるので、先に空の一覧を渡す（EF6-6）。</p>
 */
public final class MinecraftTestBootstrap implements BeforeAllCallback {
    private static final AtomicBoolean BOOTSTRAPPED = new AtomicBoolean();

    @Override
    public void beforeAll(ExtensionContext context) {
        if (BOOTSTRAPPED.compareAndSet(false, true)) {
            if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
        }
    }
}
