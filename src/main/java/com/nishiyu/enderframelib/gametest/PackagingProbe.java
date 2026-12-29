package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.EngineVersions;
import com.nishiyu.enderframelib.server.EnderFrameDataPackManager;
import io.github.bulixengine.web.Document;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * 開発の起動（runGameTestServer）と配布 JAR の起動（runPackagedGameTestServer。mods/ から読む）の両方で、MOD とエンジンの載り方を
 * 確かめる（M6f-7H-5）。
 *
 * <ul>
 *   <li>エンジンは MOD と別の JAR から載り（配布 JAR の起動では、内包したもの。どこから読んだかをログに残す）、起動時の版の照合
 *   （{@link EngineVersions}）が 3 つの成果物の版を読める。</li>
 *   <li>開発の起動には試験用サイト {@code enderframelib:blocks_test}（src/devTest。TEST_SPEC_DRAG_DROP.html）が載り、配布 JAR には
 *   載らない。サイトの有無は devTest のクラスの有無と一致する。</li>
 * </ul>
 */
final class PackagingProbe {
    private PackagingProbe() {
    }

    static void requireExpectedPackaging(GameTestHelper helper) {
        String engine = from(Document.class), mod = from(PackagingProbe.class);
        if (engine.equals(mod)) helper.fail("エンジンが MOD と同じ JAR に載っています: " + engine);
        boolean bundled = engine.contains("/META-INF/jarjar/") || engine.contains("/jij/"); // 1.21.1 は JAR の中から、26 は取り出した写しから読む
        if (mod.contains("/mods/") && !bundled) helper.fail("配布 JAR が、内包したものではないエンジンで動いています: " + engine);
        var versions = EngineVersions.loaded();
        if (versions.size() != 3 || versions.values().stream().anyMatch(java.util.Optional::isEmpty)) helper.fail("エンジンの版を照合できません: " + versions);
        EnderFrameLib.LOGGER.info("[efl_gametest] engine {} from {}", versions, engine);

        String blocks = EnderFrameDataPackManager.getHtml("enderframelib:blocks_test");
        if (devTestPresent()) {
            if (blocks == null || !blocks.contains("data-block-editor")) helper.fail("開発の起動で試験用サイト enderframelib:blocks_test が読まれていません");
        } else if (blocks != null) {
            helper.fail("配布 JAR に試験用サイト enderframelib:blocks_test が入っています");
        }
    }

    private static String from(Class<?> type) { return type.getProtectionDomain().getCodeSource().getLocation().toString(); }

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
