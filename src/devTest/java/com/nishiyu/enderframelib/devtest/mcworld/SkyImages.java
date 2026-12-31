package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** 空の絵（太陽・月・雲・エンドの空）。プレイヤーのリソースパックから実行時に読む（Minecraft のスレッド）。 */
record SkyImages(Image sun, Image moon, Image clouds, Image end) {
    /** {@code 0xAARRGGBB} の画素。 */
    record Image(int width, int height, int[] argb) { }

    static SkyImages load(ResourceManager from) {
        return new SkyImages(read(from, "environment/sun"), read(from, "environment/moon_phases"), read(from, "environment/clouds"), read(from, "environment/end_sky"));
    }

    private static Image read(ResourceManager from, String name) {
        ResourceLocation id = ResourceLocation.withDefaultNamespace("textures/" + name + ".png");
        try (InputStream in = from.open(id); NativeImage img = NativeImage.read(in)) {
            int[] out = new int[img.getWidth() * img.getHeight()];
            BlockAtlas.copy(img, 0, 0, img.getWidth(), img.getHeight(), out, 0, img.getWidth(), 1);
            return new Image(img.getWidth(), img.getHeight(), out);
        } catch (IOException e) {
            McWorld.LOG.warn("空の絵が読めない: {}", id, e);
            return new Image(1, 1, new int[1]);
        }
    }
}
