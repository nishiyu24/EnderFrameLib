package com.nishiyu.enderframelib.devtools.game;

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

/** 確かめるためのワールドを作り、離れる（描画のスレッドで呼ぶ）。 */
public final class Worlds {
    private Worlds() {}

    /** しばらく触らなくても、描く回数を落とさない（この版は、初めから落とさない）。戻すには、返した仕事をする。 */
    public static Runnable keepDrawing() { return () -> {}; }

    /** 平らなワールド（クリエイティブ・ピースフル・コマンドあり）を、フォルダー {@code name} に作って入る。 */
    public static void create(String name) {
        var settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        Minecraft.getInstance().createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1, false, false),
                r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), Minecraft.getInstance().screen);
    }

    /** 今のワールド（かサーバー）を離れて、タイトル画面へ戻る。 */
    public static void leave() {
        Minecraft.getInstance().level.disconnect();
        Minecraft.getInstance().disconnect(new TitleScreen());
    }
}
