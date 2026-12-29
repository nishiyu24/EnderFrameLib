package com.nishiyu.enderframelib.devtest.compat.mc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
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
        var settings = new LevelSettings("compat", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1, false, false),
                r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), MC.screen);
    }

    /** 今の世界（かサーバー）を離れて、タイトル画面へ戻る。 */
    public static void leave() {
        MC.level.disconnect();
        MC.disconnect(new TitleScreen());
    }
}
