package com.nishiyu.enderframelib.loader;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.targets.CommonLaunchHandler;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** ローダーへの問い合わせ。 */
public final class Loader {
    private Loader() {}

    /** クライアントの起動か（専用サーバーなら false）。 */
    public static boolean client() { return FMLEnvironment.dist.isClient(); }

    /** 開発の起動か（配布した JAR を動かしているなら false）。 */
    public static boolean development() { return !FMLEnvironment.production; }

    /** ゲームのフォルダー。 */
    public static Path gameFolder() { return FMLPaths.GAMEDIR.get(); }

    /** 設定ファイルのフォルダー。 */
    public static Path settingsFolder() { return FMLPaths.CONFIGDIR.get(); }

    /** 開発の起動で読んでいる、MOD の ID → ビルドの出力のフォルダー。 */
    public static Map<String, List<Path>> buildOutputs() { return CommonLaunchHandler.getGroupedModFolders(); }

    /** 動いているサーバー（統合サーバーも。無ければ null）。 */
    public static @Nullable MinecraftServer server() { return ServerLifecycleHooks.getCurrentServer(); }

    /** 液体の名前（Minecraft の液体は名前を持たず、ローダーが足す）。 */
    public static Component fluidName(Fluid fluid) { return fluid.getFluidType().getDescription(); }
}
