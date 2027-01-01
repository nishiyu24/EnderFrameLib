package com.nishiyu.enderframelib.client.files;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.ChosenFile;
import com.nishiyu.enderframelib.api.FileChoice;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.ProblemKind;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.function.Consumer;

/** ページが、プレイヤーにファイルを選んでもらう口。頼めるのは、手元のファイルのページ（{@link PageOrigin#OWN}）だけ。 */
public final class FileChooser {
    /** 断ったときに、ページのエラーに出す文。 */
    public static final String REFUSED = "a page can only ask for a file when it is a file of a mod, of a resource pack of the player or of the enderframelib folder; HTML from Java, from a script or from a server cannot";

    private FileChooser() {}

    /**
     * 選ぶ画面を開く。{@code chosen} は、選んだときだけ、前の画面へ戻ってから Minecraft のスレッドで呼ぶ。どのスレッドから頼んでもよい。
     *
     * @return ページが頼んでよければ true。断ったら、何も開かない
     */
    public static boolean ask(@Nullable SessionContext page, FileChoice choice, Consumer<ChosenFile> chosen) {
        if (!allowed(page)) return false;
        ClientLogicThreads.toGame(() -> {
            Minecraft mc = Minecraft.getInstance();
            Screen before = mc.screen;
            if (before instanceof FileChooserScreen) return; // ボタンを続けて押した
            mc.setScreen(new FileChooserScreen(choice, Path.of(System.getProperty("user.home")), Loader.gameFolder(), Util.ioPool(), mc, () -> mc.setScreen(before), chosen));
        });
        return true;
    }

    static boolean allowed(@Nullable SessionContext page) {
        if (page == null) return false;
        if (page.origin() == PageOrigin.OWN) return true;
        if (page.problems().add(ProblemKind.CODE, "chooseFile", REFUSED)) EnderFrameLib.LOGGER.warn("[EnderFrameLib] '{}' asked for a file: {}", page.sessionId(), REFUSED);
        return false;
    }
}
