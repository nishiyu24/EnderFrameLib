package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.server.EnderFrameDataPackManager;
import io.github.bulixengine.web.Document;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * 開発の起動（runGameTestServer）と配布 JAR の起動（runPackagedGameTestServer。mods/ から読む）の両方で、MOD とエンジンの載り方を
 * 確かめる（M6f-7H-5）。
 *
 * <ul>
 *   <li>エンジンは MOD と別の名前付きモジュール {@code io.github.bulixengine.core}（配布 JAR では jarJar で内包した JAR から、
 *   NeoForge の PLUGIN 層に載る。どこから読んだかをログに残す）。</li>
 *   <li>開発の起動には試験用サイト {@code enderframelib:blocks_test}（src/devTest。TEST_SPEC_DRAG_DROP.html）が載り、配布 JAR には
 *   載らない。サイトの有無は devTest のクラスの有無と一致する。</li>
 * </ul>
 */
final class PackagingProbe {
    static final String ENGINE_MODULE = "io.github.bulixengine.core";

    private PackagingProbe() {
    }

    static void requireExpectedPackaging(GameTestHelper helper) {
        Module engine = Document.class.getModule();
        if (!ENGINE_MODULE.equals(engine.getName()) || engine == PackagingProbe.class.getModule()) {
            helper.fail("エンジンが自分のモジュール " + ENGINE_MODULE + " に載っていません: " + engine);
        }
        var source = Document.class.getProtectionDomain().getCodeSource();
        EnderFrameLib.LOGGER.info("[efl_gametest] engine module {} from {}", engine.getName(), source == null ? "?" : source.getLocation());

        String blocks = EnderFrameDataPackManager.getHtml("enderframelib:blocks_test");
        if (devTestPresent()) {
            if (blocks == null || !blocks.contains("data-block-editor")) helper.fail("開発の起動で試験用サイト enderframelib:blocks_test が読まれていません");
        } else if (blocks != null) {
            helper.fail("配布 JAR に試験用サイト enderframelib:blocks_test が入っています");
        }
    }

    /** 開発の起動だけにある devTest のクラスが読めるか（配布 JAR には無い）。 */
    private static boolean devTestPresent() {
        try {
            Class.forName("com.nishiyu.enderframelib.devtest.BlocksTestSite", false, PackagingProbe.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
