package com.nishiyu.enderframelib.loader;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.targets.CommonLaunchHandler;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** ローダーへの問い合わせ。 */
public final class Loader {
    private Loader() {}

    /** クライアントの起動か（専用サーバーなら false）。 */
    public static boolean client() { return FMLEnvironment.dist.isClient(); }

    /**
     * 開発の起動か（プレイヤーの起動なら false）。Gradle から配布の JAR を動かす起動も、ローダーから見ると開発の起動なので、プレイヤーと同じに振る舞わせるときは
     * {@code -Denderframelib.production=true} を付ける。
     */
    public static boolean development() { return !FMLEnvironment.production && !"true".equals(System.getProperty("enderframelib.production")); }

    /** ゲームのフォルダー。 */
    public static Path gameFolder() { return FMLPaths.GAMEDIR.get(); }

    /** 設定ファイルのフォルダー。 */
    public static Path settingsFolder() { return FMLPaths.CONFIGDIR.get(); }

    /** MOD {@code id} を読んだ所: JAR 1 つか、開発の起動ではビルドの出力のフォルダー全て。 */
    public static List<Path> modFiles(String id) {
        Path file = ModList.get().getModFileById(id).getFile().getFilePath();
        return Files.isRegularFile(file) ? List.of(file) : buildOutputs().getOrDefault(id, List.of(file));
    }

    /** 開発の起動で読んでいる、MOD の ID → ビルドの出力のフォルダー。 */
    public static Map<String, List<Path>> buildOutputs() { return CommonLaunchHandler.getGroupedModFolders(); }

    /**
     * 資源のパック {@code pack} が MOD のものなら、その MOD の ID（1 つの JAR に複数あることがある）。ほかのパックなら空。名前は、ローダーが MOD の
     * パックに付けるもの（プレイヤーのパックは {@code file/}、サーバーのパックは {@code server/} で始まる）。
     */
    public static List<String> modsOf(String pack) {
        return pack.startsWith("mod/") ? List.of(pack.substring("mod/".length()).split(",")) : List.of();
    }

    /** ローダー自身のクラスか（失敗の跡から、MOD を作る人のコードを探すとき）。 */
    public static boolean isLoaderCode(String className) { return className.startsWith("net.neoforged."); }

    /** 動いているサーバー（統合サーバーも。無ければ null）。 */
    public static @Nullable MinecraftServer server() { return ServerLifecycleHooks.getCurrentServer(); }

    /** {@code player} にメニューを開いたことを、ほかの MOD に知らせる（Minecraft の口で開いたときは、ローダーが知らせる）。 */
    public static void menuOpened(ServerPlayer player, AbstractContainerMenu menu) { NeoForge.EVENT_BUS.post(new PlayerContainerEvent.Open(player, menu)); }

    /** 液体の名前（Minecraft の液体は名前を持たず、ローダーが足す）。 */
    public static Component fluidName(Fluid fluid) { return fluid.getFluidType().getDescription(); }
}
