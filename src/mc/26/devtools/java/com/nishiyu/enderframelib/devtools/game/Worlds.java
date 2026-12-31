package com.nishiyu.enderframelib.devtools.game;

import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** 確かめるためのワールドを作り、離れる（描画のスレッドで呼ぶ）。 */
public final class Worlds {
    private Worlds() {}

    /** しばらく触らなくても、描く回数を落とさない。戻すには、返した仕事をする。 */
    public static Runnable keepDrawing() {
        var limit = Minecraft.getInstance().options.inactivityFpsLimit();
        InactivityFpsLimit before = limit.get();
        limit.set(InactivityFpsLimit.MINIMIZED);
        return () -> limit.set(before);
    }

    /** 平らなワールド（クリエイティブ・ピースフル・コマンドあり）を、フォルダー {@code name} に作って入る。 */
    public static void create(String name) {
        var settings = new LevelSettings(name, GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        Minecraft.getInstance().createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1, false, false),
                r -> r.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), Minecraft.getInstance().screen);
    }

    /** 今のワールド（かサーバー）を離れて、タイトル画面へ戻る。 */
    public static void leave() {
        Minecraft.getInstance().disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
        Minecraft.getInstance().setScreen(new TitleScreen()); // サーバーから離れると、サーバーの一覧へ行く
    }
}
