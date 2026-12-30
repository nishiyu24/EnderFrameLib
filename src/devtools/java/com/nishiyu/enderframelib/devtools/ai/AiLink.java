package com.nishiyu.enderframelib.devtools.ai;

import com.nishiyu.enderframelib.devtools.mcp.McpMain;
import java.io.IOException;
import java.nio.file.Path;
import org.jetbrains.annotations.Nullable;

/** AI の道具とのつなぎの入り切り。初めは切ってあり、開くたびに、ポートと合言葉が替わる。 */
public final class AiLink {
    private final Path game;
    private final AiTools tools = new AiTools();
    private volatile @Nullable AiServer server;

    /** @param game つなぎ先を書くファイルを置く、ゲームのフォルダー */
    public AiLink(Path game) { this.game = game; }

    /** つなげるようにする。もうつなげるなら、何もしない。 */
    public synchronized void open() throws IOException { if (server == null) server = new AiServer(game, McpMain.version(), tools::call, tools::forget); }

    /** 切る。つながっている相手も切れ、AI が開いた頁は閉じる。 */
    public synchronized void close() {
        if (server != null) server.close();
        server = null;
    }

    public boolean isOpen() { return server != null; }

    /** つながっている相手の数。 */
    public int connected() {
        AiServer now = server;
        return now == null ? 0 : now.connected();
    }
}
