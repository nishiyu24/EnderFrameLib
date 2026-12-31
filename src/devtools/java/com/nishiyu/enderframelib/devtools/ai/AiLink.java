package com.nishiyu.enderframelib.devtools.ai;

import com.nishiyu.enderframelib.devtools.mcp.McpMain;
import java.io.IOException;
import java.nio.file.Path;
import org.jetbrains.annotations.Nullable;

/** AI のツールとのつなぎの入り切り。初めは切ってあり、開くたびに、ポートと合言葉が替わる。 */
public final class AiLink {
    private final Path game;
    private volatile boolean playing;
    private final AiTools tools = new AiTools(() -> playing);
    private volatile @Nullable AiServer server;

    /** @param game つなぎ先を書くファイルを置く、ゲームのフォルダー */
    public AiLink(Path game) { this.game = game; }

    /**
     * つなげるようにする。もうつなげるなら、使わせるツールだけを替える。
     *
     * @param playing ページだけでなく、ゲームそのものも操作してよいか
     */
    public synchronized void open(boolean playing) throws IOException {
        if (server == null) server = new AiServer(game, McpMain.version(), tools::call, tools::forget);
        this.playing = playing;
    }

    /** 切る。つながっている相手も切れ、AI が開いたページは閉じる。 */
    public synchronized void close() {
        if (server != null) server.close();
        server = null;
        playing = false;
    }

    /** ゲームが終わる: 切って、変えた設定を戻す。Minecraft のスレッドで呼ぶ。 */
    public void exiting() {
        close();
        tools.exiting();
    }

    public boolean isOpen() { return server != null; }

    /** ゲームそのものも操作してよいか。 */
    public boolean isPlaying() { return playing; }

    /** AI が今したこと。 */
    public AiSign sign() { return tools.sign(); }

    /** つながっている相手の数。 */
    public int connected() {
        AiServer now = server;
        return now == null ? 0 : now.connected();
    }
}
