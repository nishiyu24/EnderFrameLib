package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.EnderFrameLib;
import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.extension.ImageSource;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.HTMLMediaElement;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * MOD のビューの画像の口（公開の {@code View.Builder#images}。M6f-7G-1）: {@code http(s)} の画像は MOD の通信の規則で取り寄せ
 * （{@link WebImages}）、資源パックの名前（{@code 名前空間:パス}）はゲームの資源から読み、サーバーのページなら、無い画像をサーバーに頼む（{@link ServerImages}）。{@code data:}・クラスパスはエンジンの既定の読み方、
 * {@code item:}・{@code fluid:} ほか Minecraft が描く画像は拡張のスキーム（{@code McContent}）が答える。
 *
 * <p>ビューごとに 1 つ作る。非同期の取得が届くか失敗したら、その画像を待っていたビューにだけ {@code invalidate().images()} で知らせる（閉じたビューと
 * 前の文書では何も変わらない。以前は global の文脈の固有サイズの登録簿と SVG の取得元をエンジンへ入れ、届くたびに全てのビューを組み直した）。
 * どのスレッドから引かれてもよい（論理の側の採寸と描画の側）。</p>
 */
public final class McImages implements ImageSource {

    /** 1 つのページが使う外部の画像の合計の上限（ヒープの 1/8、128〜512 MB。4K の写真なら 1 枚 33 MB）。 */
    static final long MAX_BYTES = Math.clamp(Runtime.getRuntime().maxMemory() / 8, 128L << 20, 512L << 20);

    /** 数え直すときに、描く側も含めて引き直すのを待つ時間。 */
    static final int RECOUNT_MS = 250;

    private final PackImages pack;
    private final ServerImages server;
    private final ImageNames names;
    private final PageImages page;
    private final RefusedMedia refused = new RefusedMedia();
    private volatile boolean told;
    /** 取得が終わったときの知らせ（同じ待ち手を何度渡しても 1 度だけ呼ばれるよう、1 つの参照を使い回す）。 */
    private final Runnable onArrival = () -> {
        waited();
        swapped(); // 前の背景と入れ替わったのかもしれない
        arrived();
    };
    /** 結んだビュー（弱い参照: ビューの一覧〈{@code ClientViews}〉がこの口を値に持つので、ビューを生かし続けない）。 */
    private volatile java.lang.ref.WeakReference<View> view = new java.lang.ref.WeakReference<>(null);

    public McImages(PackImages pack, ServerImages server, ImageNames names) { this(pack, server, names, MAX_BYTES); }

    McImages(PackImages pack, ServerImages server, ImageNames names, long maxBytes) {
        this.pack = pack;
        this.server = server;
        this.names = names;
        this.page = new PageImages(maxBytes);
    }

    /** このビューの画像として結ぶ（作ったビューを渡す。届いた知らせの宛先）。 */
    public void attach(View view) {
        this.view = new java.lang.ref.WeakReference<>(view);
        view.addLifecycleListener(new io.github.bulixengine.host.ViewLifecycleListener() {
            @Override
            public void onDocumentAttached(io.github.bulixengine.web.Document document) {
                page.clear();
                refused.clear();
                // error は要素にだけ届くので、上から捕まえる
                document.addEventListener("error", e -> {
                    if (e.getTarget() instanceof HTMLMediaElement video) refused.missing(video.getAttribute("src"), Refusal::ofVideo);
                }, true);
            }
        });
    }

    @Override
    public HostImage load(String src) {
        if (src == null || src.isBlank() || src.startsWith("data:")) return null;
        if (src.startsWith("http://") || src.startsWith("https://")) {
            // 遠くの GIF は動画の再生が動かす（固有の大きさも再生が知らせる）ので、画像としては取らない
            HostImage image = WebImages.isGifName(src) ? null : web(src);
            if (image == null && !isPending(src)) {
                refused.missing(src, Refusal::ofImage);
                if (!WebImages.isGifName(src)) names.missing(src);
            } else if (image == null) {
                names.waits(src);
            }
            return image;
        }
        String full = names.here(src);
        HostImage image = full == null ? null : pack.load(full, names);
        if (image == null && full != null && !full.equals(src)) image = pack.load(src, names);
        String asked = image != null ? null : names.atServer(src);
        if (asked != null) image = counted(asked, () -> server.load(asked, names.page(), onArrival));
        if (image != null) return image;
        if (isPending(src)) names.waits(src);
        else names.missing(src);
        return null;
    }

    private @Nullable HostImage web(String src) { return counted(src, () -> WebImages.get(src, onArrival)); }

    /** 届いた画像を、1 つのページの上限に数えて使わせる。 */
    private @Nullable HostImage counted(String name, Supplier<@Nullable HostImage> get) {
        Long before = page.kept(name);
        if (before != null && !mayUse(name, before)) return null; // 使わせない画像を、また取り寄せない
        HostImage image = get.get();
        return image != null && mayUse(name, ImageMemory.bytes(image)) ? image : null;
    }

    private void waited() { names.arrived(this::isPending); }

    private boolean mayUse(String src, long bytes) {
        PageImages.Answer answer = page.ask(src, bytes);
        if (answer == PageImages.Answer.RECOUNT) recount();
        if (answer == PageImages.Answer.REFUSE && !told) {
            told = true;
            EnderFrameLib.LOGGER.warn("[EnderFrameLib] a page uses more images from the web or the server than one page can ({} MB). {} is not shown", MAX_BYTES >> 20, src);
        }
        return answer == PageImages.Answer.USE;
    }

    /** 全ての画像を引き直させ、引かれなかったものを使い終えたとみなす。今は組み立てか描画の途中なので、後で始める。 */
    private void recount() {
        View v = view.get();
        if (v == null || v.isClosed()) return;
        v.post(w -> {
            v.invalidate().images();
            w.setTimeout(() -> {
                page.recounted();
                v.invalidate().images();
            }, RECOUNT_MS);
        });
    }

    /** ページから要素が外れたか、画像が替わった。 */
    public void swapped() { page.swapped(); }

    /** ページが使っている、網とサーバーの画像のバイト数。 */
    public long bytes() { return page.total(); }

    /** 上限を超えて、使わせなかった画像があるか。 */
    public boolean full() { return page.full(); }

    /**
     * 網かサーバーから取り寄せている途中か。途中だと答えないと、エンジンは答えの無い {@code <img>} へすぐに {@code error} を送る。GIF は動画の再生が成否を
     * 知らせるので、ここでは待たせない。
     */
    @Override
    public boolean isPending(String src) {
        if (src == null) return false;
        boolean web = src.startsWith("http://") || src.startsWith("https://");
        String name = web ? src : names.atServer(src);
        return name != null && !page.refused(name) && (page.waits(name) || (web ? WebImages.awaited(name) : server.awaited(name)));
    }

    /** 設定か yt-dlp のせいで出なかった画像・動画（EF5-3）。 */
    public RefusedMedia refused() { return refused; }

    /** 外部のメディアの許可が変わった: 出なかった画像と動画を、ページを読み直さずにもう 1 度引かせる（EF5-3）。 */
    public void allowanceChanged() {
        refused.clear();
        arrived();
        View v = view.get();
        if (v == null || v.isClosed()) return;
        v.post(w -> {
            var videos = w.getDocument().querySelectorAll("video[src], audio[src]");
            for (int i = 0; i < videos.getLength(); i++) {
                // 失敗した再生は、同じ値を書くと開き直す
                if (videos.item(i) instanceof HTMLMediaElement video && video.getError() != null) video.setAttribute("src", video.getAttribute("src"));
            }
        });
    }

    /** 資源パックを読み直した: ビューに画像を引き直させる。 */
    public void resourcesReloaded() {
        arrived();
    }

    private void arrived() {
        View v = view.get();
        if (v != null && !v.isClosed()) v.invalidate().images();
    }
}
