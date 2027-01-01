package com.nishiyu.enderframelib.devtools.devkit;

import com.nishiyu.enderframelib.resource.McResources;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;

/**
 * Web開発者向け「ブラウザプレビュー＆Web標準DevKit」エクスポーター。
 *
 * Chrome / Edge / Firefox および VS Code Live Server 上で、Minecraft を起動することなく
 * 標準 HTML5 / CSS3 と EnderFrameLib の拡張カスタム要素 (&lt;mc-slot&gt;, &lt;mc-inventory&gt;, &lt;mc-bar&gt;)、
 * リアクティブ属性 (data-model, data-bind, data-if, data-for) を完全再現する
 * スタンドアロン開発キットを出力する。
 *
 * 何が壊れていたか: 以前はプレビュー用に独自の UA 相当スタイル
 * （enderframe-devkit.css）を持っていたため、プレビューで作った見た目が
 * ゲーム内で再現しなかった。現在は Minecraft の要素のスタイル（minecraft.css）・組み込みテーマを**そのまま同梱**し、
 * プレビュー専用のスタイルはプレビューページ自身の枠組みだけに限る。要素の既定値はブラウザーの UA シートに任せる（エンジンの ua.css は
 * HTML 標準の既定値だけを持つ。エンジンの内部の UA シートと忠実度の採取のページは M6f-7E で書き出すのをやめた）。
 */
public final class WebDevKitExporter {
    private static final Logger LOGGER = LoggerFactory.getLogger(WebDevKitExporter.class);

    private static final String DEV_KIT_JS = "/assets/enderframelib_devtools/preview/enderframe-devkit.js";
    private static final String PLAYGROUND_HTML = "/assets/enderframelib_devtools/preview/preview-playground.html";
    /** ホストの要素の既定のスタイル（{@code McHostElements#STYLE_SHEET}。ゲーム内では利用者の層）の出力名。 */
    private static final String MINECRAFT_CSS_FILE = "enderframe-minecraft.css";
    private static final String MINECRAFT_CSS = "/assets/enderframelib/css/minecraft.css";
    private static final String DEV_KIT_CSS = "/assets/enderframelib_devtools/preview/enderframe-devkit.css";

    private WebDevKitExporter() {}

    /**
     * 指定ディレクトリ（通常は &lt;gameDir&gt;/enderframe_devkit）へ DevKit 一式を出力する。
     */
    public static Path exportDevKit(Path baseDir) throws IOException {
        Path outDir = baseDir.resolve("enderframe_devkit");
        Files.createDirectories(outDir);

        write(outDir.resolve(MINECRAFT_CSS_FILE), McResources.readClasspath(MINECRAFT_CSS));
        for (String theme : McResources.THEMES) {
            write(outDir.resolve(themeFile(theme)), McResources.theme("enderframelib:" + theme + ".css"));
        }
        write(outDir.resolve("enderframe-devkit.css"), readResource(DEV_KIT_CSS));
        write(outDir.resolve("enderframe-devkit.js"), readResource(DEV_KIT_JS));
        write(outDir.resolve("preview-playground.html"), buildPlaygroundHtml());

        LOGGER.info("Exported Web Developer Kit to: {}", outDir.toAbsolutePath());
        return outDir;
    }

    private static String themeFile(String theme) {
        return "theme-" + theme + ".css";
    }

    private static void write(Path path, String content) throws IOException {
        Files.writeString(path, content, StandardCharsets.UTF_8);
    }

    static String buildPlaygroundHtml() {
        String options = McResources.THEMES.stream().map(theme -> "<option>" + theme + "</option>").collect(Collectors.joining("\n                "));
        return readResource(PLAYGROUND_HTML).replaceFirst("<option>dark</option><!--.*?-->", options);
    }

    /** {@link #buildPlaygroundHtml} などが読む同梱の資源（無ければ空。警告を出す）。 */
    static String readResource(String path) {
        try (InputStream is = WebDevKitExporter.class.getResourceAsStream(path)) {
            if (is == null) {
                LOGGER.warn("DevKit resource not found: {}", path);
                return "";
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("Failed to read DevKit resource: {}", path, e);
            return "";
        }
    }
}
