package com.nishiyu.enderframelib.devtest.compat.mc;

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

/** 確かめるための世界を作り、離れる（描画のスレッドで呼ぶ）。 */
public final class Worlds {
    private static final Minecraft MC = Minecraft.getInstance();

    private Worlds() {}

    /** 平らな世界（クリエイティブ・ピースフル・コマンドあり）を作って入る。 */
    public static void create(String name) {
        MC.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED); // しばらく触らないと、描く回数を落とすため
        var settings = new LevelSettings("compat", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1, false, false),
                r -> r.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), MC.screen);
    }

    /** 今の世界（かサーバー）を離れて、タイトル画面へ戻る。 */
    public static void leave() {
        MC.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
        MC.setScreen(new TitleScreen()); // サーバーから離れると、サーバーの一覧へ行く
    }
}
