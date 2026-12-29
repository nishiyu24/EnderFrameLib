package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.textures.TextureFormat;

/** エンジンが描いた GL のテクスチャの番号を、Minecraft のテクスチャとして見せる。番号の物はエンジンの物なので、消さない。 */
final class PageGlTexture extends GlTexture {
    PageGlTexture(int id, int width, int height, int mipLevels) {
        super(USAGE_TEXTURE_BINDING, "enderframelib page " + id, TextureFormat.RGBA8, width, height, 1, mipLevels, id);
    }

    @Override
    public void close() {}
}
