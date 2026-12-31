package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import org.jetbrains.annotations.Nullable;

/** ページの {@code <script>} のための、ゲームに 1 つの用意（EF12-3）: 入っている実行系と、ページが残した値。 */
public final class PageScripting {
    /** 残した値をファイルに書く間隔（tick）。 */
    private static final int WRITE_TICKS = 100;

    private static volatile @Nullable PageScripting game;

    final @Nullable PageScriptRuntime runtime;
    final PageStorage storage;
    /** もう知らせた訳。サーバーが選ぶ名前を入れない（増え続ける）。 */
    final Set<String> told = ConcurrentHashMap.newKeySet();
    private int ticks;

    PageScripting(@Nullable PageScriptRuntime runtime, PageStorage storage) {
        this.runtime = runtime;
        this.storage = storage;
    }

    /** ゲームの始めに 1 度。{@code folder} は、ページが残した値を置くフォルダー。 */
    public static void start(ClientEvents events, Path folder) {
        PageScripting scripting = new PageScripting(PageScriptRuntime.find(), new PageStorage(folder));
        use(scripting);
        events.tickEnd(() -> {
            if (++scripting.ticks % WRITE_TICKS == 0 && scripting.storage.changed()) Util.ioPool().execute(scripting.storage::write);
        });
        events.exiting(scripting.storage::write);
    }

    /** これから開くページが使うもの（試験が替える。null なら、どのページのスクリプトも動かない）。 */
    static void use(@Nullable PageScripting scripting) { game = scripting; }

    static @Nullable PageScripting current() { return game; }

    void tellOnce(String why) { if (told.add(why)) EnderFrameLib.LOGGER.warn("[EnderFrameLib] {}", why); }
}
