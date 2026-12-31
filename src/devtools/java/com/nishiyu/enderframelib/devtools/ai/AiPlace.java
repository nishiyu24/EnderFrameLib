package com.nishiyu.enderframelib.devtools.ai;

import com.nishiyu.enderframelib.loader.Loader;
import java.net.InetSocketAddress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.jetbrains.annotations.Nullable;

/**
 * 今いる所で、AI のツールを動かしてよいか。ほかの人のサーバーでは、見るツールも操作するツールも全て断る（2026-12-31 の利用者の決定）: ほかの人の書いた文を
 * AI に渡さず、自動操作にも使わせない。
 */
enum AiPlace {
    /** ワールドにいない、自分だけのワールド、開発の起動で自分の PC のサーバー。 */
    OWN(null),
    /** 自分のワールドだが、LAN に公開していて、ほかの人も入れる。 */
    SHARED("The AI tools are off while this world is open to LAN, because other people can be in it."),
    /** ほかのサーバー。 */
    OTHERS("The AI tools do not work on servers. They work on the title screen, in single-player worlds, and in development runs on a server on the same computer.");

    /** 断る文（断らなければ null）。 */
    final @Nullable String refusal;

    AiPlace(@Nullable String refusal) { this.refusal = refusal; }

    /** Minecraft のスレッドで。 */
    static AiPlace now() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return OWN; // ゲームの無い試験
        ClientPacketListener server = mc.getConnection();
        if (server == null && mc.level == null) return OWN;
        boolean here = server != null && server.getConnection().getRemoteAddress() instanceof InetSocketAddress at && at.getAddress() != null && at.getAddress().isLoopbackAddress();
        return of(mc.hasSingleplayerServer(), mc.hasSingleplayerServer() && mc.getSingleplayerServer().isPublished(), Loader.development() && here);
    }

    /**
     * ワールドにいるとき。
     *
     * @param mine  ワールドを動かしているのが、このゲームか
     * @param open  それを LAN に公開しているか
     * @param local 開発の起動で、同じ PC のサーバーにつないでいるか
     */
    static AiPlace of(boolean mine, boolean open, boolean local) {
        if (mine) return open ? SHARED : OWN;
        return local ? OWN : OTHERS;
    }
}
