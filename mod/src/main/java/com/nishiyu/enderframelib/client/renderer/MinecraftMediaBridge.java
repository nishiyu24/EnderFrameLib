package com.nishiyu.enderframelib.client.renderer;

import io.github.bulixengine.core.paint.model.PaintItem;
import io.github.bulixengine.core.paint.model.ElementType;
import io.github.bulixengine.core.paint.model.CanvasContent;
import io.github.bulixengine.core.paint.model.VideoContent;
import com.nishiyu.enderframelib.client.media.MediaSettings;
import com.nishiyu.enderframelib.client.media.WebVideo;
import com.nishiyu.enderframelib.client.media.WebVideos;
import io.github.bulixengine.core.net.MediaUrls;
import io.github.bulixengine.core.paint.resource.ImageProvider;
import io.github.bulixengine.core.paint.resource.VideoPlaceholder;
import io.github.bulixengine.core.raster.Pixmap;
import net.minecraft.core.BlockPos;

import java.util.Map;
import com.nishiyu.enderframelib.client.Canvas2DContext;

/**
 * 描画コアの {@link ImageProvider} の Minecraft 版（M6f-7C の橋 {@code HostedViews} の画像の読み方の基。<b>M6f-7G-2・3 で消す</b>）。
 * 動画とキャンバスを、コアが読める画素（{@link Pixmap}）にして渡す。画像（HTTP・資源パック・状態効果・流体）は M6f-7G-1 で公開の画像の口
 * （{@code McImages}・{@code McContent} のスキーム）へ移したので、ここは {@code data:}・クラスパスを標準の解決に任せるだけ。
 *
 * <p>動画は、再生の維持（音声の位置・{@code keepAlive}）とフレームの更新をここで行い、
 * 届いたフレームを同じ {@code Pixmap} に書き込んで返す（GPU 側は中身の更新を検知して上げ直す）。
 * 描画スレッドでだけ使う。
 */
final class MinecraftMediaBridge implements ImageProvider {

    static final MinecraftMediaBridge INSTANCE = new MinecraftMediaBridge();

    /** 動画を再生できない環境の {@code <video>} に描く画（M6e）。 */
    private final VideoPlaceholder unsupportedVideo = new VideoPlaceholder();

    // 動画の再生維持に必要な、描画パスごとの文脈
    private boolean playAudio, audio2D;
    private String sessionId = "";
    private BlockPos audioPos;

    private MinecraftMediaBridge() {}

    /** 描画の前に、そのパスの音声の文脈を渡す。 */
    void begin(PaintRequest pass) {
        this.playAudio = pass.playAudio();
        this.audio2D = pass.is2DAudio();
        this.sessionId = pass.sessionId() == null ? "" : pass.sessionId();
        this.audioPos = pass.audioPos();
    }

    void clear() {
        canvasMods.clear();
    }

    /** 画像の名前は標準の解決（{@code data:}・クラスパス）だけ。ホストの画像はビューの画像の口が先に答える（M6f-7G-1）。 */
    @Override
    public Image load(String src, int boxW, int boxH) {
        return ImageProvider.standard().load(src, boxW, boxH);
    }

    /** 遠くの GIF（動画の再生が動かす {@code <img>}）の固有の大きさ: 再生が分かった大きさ（{@link WebVideos#videoSize}）。 */
    @Override
    public int[] intrinsicSize(String src) {
        int[] size = WebVideos.videoSize(src);
        return size != null ? size : ImageProvider.standard().intrinsicSize(src);
    }

    @Override
    public Image load(PaintItem item, int boxW, int boxH) {
        if (item.type() == ElementType.VIDEO) return video(item, boxW, boxH);
        if (item.type() == ElementType.CANVAS) return canvas(item);
        return load(item.text(), boxW, boxH);
    }

    /** 描いた回数（{@code modCount}）を最後に {@code Pixmap} へ知らせた時点。キャンバスごと。 */
    private final Map<Pixmap, Long> canvasMods = new java.util.WeakHashMap<>();

    /**
     * {@code <canvas>}: 2D コンテキストの画素（{@code Pixmap}）をそのまま渡す。描き足されたら版を進めて GPU に上げ直させる。
     * 何も描いていなければ描かない。
     */
    private Image canvas(PaintItem el) {
        String session = sessionId.isEmpty() ? "unknown" : sessionId;
        Canvas2DContext ctx = Canvas2DContext.get(session, el.baseId());
        if (ctx == null) return null;
        if (el.content() instanceof CanvasContent size) ctx.adoptSize(size);
        return canvasImage(ctx, canvasMods);
    }

    static Image canvasImage(Canvas2DContext ctx, Map<Pixmap, Long> seen) {
        synchronized (ctx) {
            if (ctx.context2d().modCount() == 0) return null;
            Pixmap bitmap = ctx.context2d().bitmap();
            Long last = seen.get(bitmap);
            long now = ctx.context2d().modCount();
            if (last == null || last != now) {
                bitmap.markChanged();
                seen.put(bitmap, now);
            }
            return new Image(bitmap, ctx.width(), ctx.height());
        }
    }

    /**
     * 動画の再生を維持（音声の位置・{@code keepAlive}）してフレームを進め、その画素を返す。この環境で再生できなければ
     * 「再生できない」の画を描く（M6e。GIF の名前の動画はこの口の外なので描かない）。
     */
    private Image video(PaintItem el, int boxW, int boxH) {
        String src = el.text();
        if (src == null || src.isEmpty()) return null;
        if (MediaSettings.allowExternalMedia && MediaUrls.isSupportedExternalVideoUrl(src) && !MediaUrls.mayBeGif(src)
                && !WebVideos.decoder().supported()) {
            return unsupportedVideo.at(boxW, boxH);
        }
        WebVideo video = WebVideos.get(src);
        if (video == null) return null;
        if (video.isUnsupported()) return unsupportedVideo.at(boxW, boxH); // 取得できたが、この OS で解けない形式
        VideoContent media = el.content() instanceof VideoContent v ? v : VideoContent.PLAIN;
        video.applyMediaAttributes(media.loop(), media.muted());
        video.applyControls(WebVideos.controlsOf(sessionId)); // 要素の再生の操作（M6i ⑤）
        if (audio2D) video.keepAlive2D(sessionId);
        else if (playAudio) video.keepAlive(audioPos, sessionId);
        video.updateFrame();
        if (!video.isInitialized()) return null;
        Pixmap frame = video.cpuFrame();
        if (frame == null) return null;
        return new Image(frame, video.width(), video.height());
    }
}
