package com.nishiyu.enderframelib.loader;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuConstructor;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.targets.CommonLaunchHandler;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.apache.commons.lang3.function.TriFunction;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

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

    /**
     * 資源のパック {@code pack} が MOD のものなら、その MOD の ID（1 つの JAR に複数あることがある）。ほかのパックなら空。名前は、ローダーが MOD の
     * パックに付けるもの（遊ぶ人のパックは {@code file/}、サーバーのパックは {@code server/} で始まる）。
     */
    public static List<String> modsOf(String pack) {
        return pack.startsWith("mod/") ? List.of(pack.substring("mod/".length()).split(",")) : List.of();
    }

    /** ローダー自身のクラスか（失敗の跡から、MOD を作る人のコードを探すとき）。 */
    public static boolean isLoaderCode(String className) { return className.startsWith("net.neoforged."); }

    /** 動いているサーバー（統合サーバーも。無ければ null）。 */
    public static @Nullable MinecraftServer server() { return ServerLifecycleHooks.getCurrentServer(); }

    /** サーバーが開くときに書いた中身を受け取って、クライアントの側を作るメニューの型。 */
    public static <M extends AbstractContainerMenu> MenuType<M> menuType(TriFunction<Integer, Inventory, RegistryFriendlyByteBuf, M> client) {
        return IMenuTypeExtension.create(client::apply);
    }

    /** {@code player} にメニューを開く。{@code data} は、クライアントの側を作る中身。開けなければ false。 */
    public static boolean openMenu(ServerPlayer player, Component title, MenuConstructor menu, Consumer<RegistryFriendlyByteBuf> data) {
        return player.openMenu(new SimpleMenuProvider(menu, title), data).isPresent();
    }

    /** 液体の名前（Minecraft の液体は名前を持たず、ローダーが足す）。 */
    public static Component fluidName(Fluid fluid) { return fluid.getFluidType().getDescription(); }
}
