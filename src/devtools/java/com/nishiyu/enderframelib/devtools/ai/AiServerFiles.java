package com.nishiyu.enderframelib.devtools.ai;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.devtools.page.OnGame;
import com.nishiyu.enderframelib.server.PageWatch;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

/**
 * サーバーのページ（ワールドに貼ったページなど）の、直したファイル。サーバーは 1 秒に 1 回しか見ないので、ツールが答える前に見てもらい、届くのを待つ。同じゲームの中の
 * サーバーだけ: 別のプロセスのサーバーのページは、今までどおり、見張りの後に替わる。
 */
final class AiServerFiles {
    /** 送り直したページが届くのを待つ上限。CSS だけの変化は、文書が替わらないので、ここまで待つ。 */
    private static final long MOST_MS = 500;

    private @Nullable PageWatch watch;

    /** 直したファイルがあれば、そのページが届くまで待つ。ツールを動かすスレッドで呼ぶ。 */
    boolean readAgain() {
        MinecraftServer server = OnGame.call(() -> {
            Minecraft mc = Minecraft.getInstance(); // 単体試験では無い
            return mc == null ? null : mc.getSingleplayerServer();
        });
        List<Integer> before = versions();
        if (server == null || before.isEmpty()) return false;
        if (watch == null) watch = PageWatch.open();
        if (!watch.lookNow(server)) return false;
        for (long end = System.currentTimeMillis() + MOST_MS; versions().equals(before) && System.currentTimeMillis() < end; ) {
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return true;
    }

    /** サーバーのページごとの、文書を入れた回数。 */
    private static List<Integer> versions() { return OnGame.call(() -> ClientWebManager.sessions().stream().filter(s -> s.kind() == SessionKind.SERVER).map(SessionContext::documentVersion).toList()); }
}
