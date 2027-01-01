package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.template.ClientTemplate;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.PageProblems;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.ErrorReport;
import io.github.bulixengine.host.FocusInfo;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.host.HostInput;
import io.github.bulixengine.host.InputResult;
import io.github.bulixengine.host.View;
import io.github.bulixengine.host.ViewLifecycleListener;
import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 1つのWebセッション（GUI画面、コンテナ画面、ブロック面、HUD、アイテム等）に関するクライアント状態。
 *
 * <p>DOM・スタイル・レイアウト・スクロール・フォーカス・入力・描画は公開の {@link View}（{@link #view()}。エンジンの計画書 §2.5 の M6f-7C）が持つ。
 * ここは Minecraft 側にしかないもの（論理の側の直列の列、サーバー同期、HUD、キャンバス、リアクティブ状態、テンプレート変数の記録）を足す。
 * 文書を結ぶ・外す知らせは公開の寿命の知らせ（{@link ViewLifecycleListener#onDocumentAttached}・{@code #onDocumentDetached}。
 * M6f-7G-4 で内部の橋 {@code HostedViews} から移した）で受ける。</p>
 *
 * <p>論理の側（DOM・タイマー・入力の振り分け・組み立て）は全て {@link #post} の列の上で動く（決定 CE。共有の実行器の上でセッションごとに
 * 1 つずつ）。描画の側（Minecraft の描画スレッド）は確定したフレーム（{@link #frame}）と、ビューの描画（{@code render}・{@code texture}）だけを
 * 使う。</p>
 */
public final class SessionContext {

    /** 文書が大きさを決める前の既定の大きさ（CSS px）。 */

    private final String sessionId;
    /** このページのための仕事の時間（部品を作るときに渡すので、初めに作る）。 */
    private final WorkTimes work = new WorkTimes();
    private final SessionLoop loop = new SessionLoop(ClientLogicThreads.executor(), () -> inUse(ClientFrameClock.now()));
    private final View view;
    private final SessionInput input;
    private final ReactiveStateStore stateStore;
    /** サーバーの UI との同期（届いたページと値・頼む間隔・画面の大きさ。M4-6b で分けた）。 */
    private final ServerSync sync = new ServerSync(this);
    private final Map<String, WebSceneContext> scenes = new ConcurrentHashMap<>();
    /** ゴーストのアイテムとエンティティの上に描く要素（論理の側。文書の変化だけで覚え直す）。 */
    private final MarkedElements ghosts = new MarkedElements(MarkedElements.GHOST_ITEM);
    private final MarkedElements mounts = new MarkedElements(MarkedElements.MOUNT_ENTITY);
    private final MarkedElements menuSlots = new MarkedElements("data-slot", "[data-slot], slot");
    private final MarkedElements videos = new MarkedElements("src", "video");
    /** 欄の最後の値のコピー（EF1-13）。 */
    private final FieldValues fields = new FieldValues();
    private final LastAnswers lastAnswers = new LastAnswers();
    private final LiveHostContent liveContent;
    /** 動画の音を鳴らす場所（レンダラーが描くたびにコピーし、描画のスレッドの音の出口が読む。M6f-7G-3）。 */
    private volatile com.nishiyu.enderframelib.client.media.AudioPlace audioPlace = com.nishiyu.enderframelib.client.media.AudioPlace.NONE;
    /** 前の {@link #takeUnseenAudio} の後に描かれたか（描画のスレッドだけ）。 */
    private boolean drawnSince;
    private long mountsVersion = -1;
    private List<ElementHandle> mountHandles = List.of();

    private final SessionHud hud = new SessionHud();

    /** 文書の MOD の束縛（pub/sub・HUD・テンプレート変数。論理の側。ビューを作る途中の片付けより先に作る）。 */
    private final SessionBindings bindings = new SessionBindings(this);
    /** Minecraft のスレッドが最後にコピーしたテンプレート変数の値（{@link #requestTick}。まだ無ければ null。M3f-9b）。 */
    private volatile Map<String, String> env = null;
    /** フレームの頼み（{@link #requestTick}）を列へ入れ済みか（1 つにまとめる）と、その時刻。 */
    private final AtomicBoolean tickQueued = new AtomicBoolean();
    private volatile double tickAt;
    /** ビューの時刻（最後にビューへ渡したゲームの時刻。ミリ秒）。 */
    private volatile double nowMs;
    private final SessionPace pace = new SessionPace();
    /** ビューが休んでいる（時計も止まっている。{@link #catchUp}）。 */
    private volatile boolean resting;
    /** ページに、時刻で動く Minecraft の中身がある。 */
    private volatile boolean live;
    /** ビューに最後に知らせた、見えるか（論理の側）。 */
    private boolean visible = true;
    /** 見えなくても動かすか（{@code ClientSession} と、映している画面のブロックが別々に決める）。 */
    private volatile boolean runsWhenHidden;
    private boolean screenRunsWhenHidden;
    /** ビューの細かさ（1 CSS px の画素数。最後に頼んだ値）。 */
    private volatile float dpr;
    /** ビューに最後に渡した細かさ（Minecraft のスレッドだけが読み書きする）。 */
    private float viewDpr;
    /** 利用者の API が登録した時計（番号 → 登録。{@link ClientScheduler}。セッションと共に消える）。 */
    final java.util.Map<Integer, ClientScheduler.Entry> apiTimers = new java.util.concurrent.ConcurrentHashMap<>();
    /**
     * 利用者の MOD がクライアントの API（{@code EnderFrameClientAPI#open}・{@code #hud}）で開いたか。持ち主が閉じるまで残し、ワールドを
     * 離れても閉じない（{@link ClientWorld#leave}。M6f-7H-7B）。
     */
    private volatile boolean clientOwned;
    /** 論理の側が最後に確定したフレームと事実（描画の側が読む唯一の欄）。 */
    private volatile SessionFrame frame;

    public SessionContext(String sessionId) {
        this(sessionId, PageSize.UNKNOWN);
    }

    SessionContext(String sessionId, PageSize size) {
        this.sessionId = sessionId;
        PageTool.get().opens(this);
        work.asked();
        this.dpr = size.dpr();
        this.viewDpr = size.dpr();
        this.frame = SessionFrame.empty(size.width(), size.height());
        this.liveContent = new LiveHostContent(sessionId, id -> stateStore().entityPose(id));
        // ストアを先に作る: ビューは作る途中で空の文書を入れ、その前の文書の片付け（{@link #onClose}）を呼ぶ
        this.stateStore = new ReactiveStateStore(sessionId, this::view, task -> onLogic(work.timed(WorkPart.VALUES, task)), problems);
        // 入力の部品も先に作る: ビューが作る途中で入れる最初の空の文書にもリスナーを付ける（M6f-7E）
        this.input = new SessionInput(this);
        stateStore.onControls(input::controlsChanged);
        this.elements = new PageElements(sessionId, PageElements.LIMIT, this::imagesSwapped);
        this.view = work.timed(WorkPart.VIEW, "", () -> ClientViews.create(size.width(), size.height(), size.dpr(), files.images(sessionId),
                b -> {
                    b.resources(files::style);
                    b.onError(e -> broke(e.source() == ErrorReport.Source.EVENT_LISTENER ? e.detail() : (e.source() + " " + e.detail()).strip(), e.error()));
                    if (scripts != null) scripts.into(b);
                    b.lifecycleListener(new DocumentHooks()); // 最初の文書（最初のスクリプトの前）から結ぶ（M6f-7G-4）
                    // 動画の音はセッションが最後に描かれた場所で OpenAL から鳴らす（M6f-7G-3。再生はエンジンの標準の <video>）
                    b.audio(video -> new com.nishiyu.enderframelib.client.media.McAudioOutput(() -> audioPlace));
                    // Minecraft だけが描く中身（場面はこのセッションの WebSceneContext から引く。M6f-7F）
                    b.withoutDefaultExtension(com.nishiyu.enderframelib.dom.McHostElements.class)
                            .extension(new com.nishiyu.enderframelib.dom.McHostElements(new com.nishiyu.enderframelib.client.renderer.McContent(sessionId)));
                    b.extension(io.github.bulixengine.host.OfficialExtensions.scene3d()); // ページの窓 <viewport-3d> と、それに映す場面を作る Java の API（エンジンの公式の 3D 拡張）
                    PageExtensions.forEach(sessionId, b::extension);
                }));
        input.viewCreated();
    }

    /** 利用者の MOD がクライアントの API で開いたセッションにする（ワールドを離れても残す）。 */
    public void markClientOwned() { clientOwned = true; }

    /** 利用者の MOD がクライアントの API で開いたか（ワールドを離れても残す）。 */
    public boolean clientOwned() { return clientOwned; }

    /** サーバーを通さずに開いたページの持ち主（作った直後に決める。ほかのページなら null）。 */
    private volatile @Nullable PageOwner owner;

    public void owner(PageOwner owner) { this.owner = owner; }

    public @Nullable PageOwner owner() { return owner; }

    /** ツールが自分のために開いたページか（{@link PageOwner#isTool}）。 */
    public boolean ofTool() { return owner != null && owner.isTool(); }

    /** サーバーのものか（サーバーが閉じられ、閉じてもまた頼める）。クライアントの MOD かスクリプトが開いたページは違う。 */
    public boolean ofServer() { return !clientOwned && owner == null; }

    /** このセッションを使っている画面の記録（最後に結んだ画面のもの。無ければ null。替えるのは Minecraft のスレッド。EF2-1）。 */
    private volatile @org.jetbrains.annotations.Nullable ScreenHold screenHold;

    public @org.jetbrains.annotations.Nullable ScreenHold screenHold() {
        return screenHold;
    }

    public void screenHold(@org.jetbrains.annotations.Nullable ScreenHold hold) {
        boolean changed = (hold == null) != (screenHold == null);
        screenHold = hold;
        if (changed) input.screenChanged();
    }

    /** 文書の種類。開く側（Minecraft のスレッド）か文書を入れる論理の側が書き、画面が閉じるときに待たずに読む。 */
    private volatile SessionKind kind = SessionKind.LOCAL;

    public SessionKind kind() { return kind; }

    public void setKind(SessionKind kind) { this.kind = kind; }

    /** 読めなかったテンプレート（読めていれば null。EF5-3）。 */
    private volatile @org.jetbrains.annotations.Nullable String missingTemplate;

    public @org.jetbrains.annotations.Nullable String missingTemplate() { return missingTemplate; }

    public void missingTemplate(@org.jetbrains.annotations.Nullable String templateId) { missingTemplate = templateId; }

    private final PageElements elements;

    /** 要素の数の上限と、今の数。 */
    PageElements elements() { return elements; }

    private void imagesSwapped() {
        var images = view == null ? null : ClientViews.images(view); // 最初の文書は、ビューを作る途中で入る
        if (images != null) images.swapped();
    }

    /** 今のページで起きたエラー。 */
    private final PageProblems problems = new PageProblems();

    public PageProblems problems() { return problems; }

    /** このページのための仕事の時間（聞く物が付くまで、測らない）。 */
    public WorkTimes work() { return work; }

    /** ページのために動かした Java のコード {@code what} が失敗した（どのスレッドからでもよい）。ページとほかの受け手は続く。 */
    private void broke(String what, Throwable error) {
        if (problems.failed(what, error)) EnderFrameLib.LOGGER.error("[EnderFrameLib] page '{}': {} failed", sessionId, what.isEmpty() ? "a task" : what, error);
    }

    /** ページが読んだファイル（下の {@code view} を作る途中から使う）。 */
    private final PageFiles files = new PageFiles(problems, work);

    public PageFiles files() { return files; }

    /** ページの {@code <script>}（ゲームの用意が無ければ null）。 */
    private final @Nullable PageScripts scripts = PageScripts.of(files, problems, work);

    @Nullable PageScripts scripts() { return scripts; }

    /** ページがどこから来たか（EF10-4）。ページを読むたびに決め直す。どのスレッドから読んでもよい。 */
    public PageOrigin origin() { return files.origin(); }

    private final SessionUse use = new SessionUse();
    private final SessionStats stats = new SessionStats();

    public SessionStats stats() { return stats; }

    /** このセッションを使っている側の記録。 */
    public SessionUse use() {
        return use;
    }

    /** 動画の音を鳴らす場所をコピーする（レンダラーが描くたびに。描画のスレッド）。 */
    public void audioPlace(com.nishiyu.enderframelib.client.media.AudioPlace place) {
        this.audioPlace = place;
        this.drawnSince = true;
    }

    /** フレームの終わりに 1 回: このフレームに描かれなかったセッションの、最後に音を鳴らした場所（描かれていれば null。描画のスレッド）。 */
    com.nishiyu.enderframelib.client.media.@org.jetbrains.annotations.Nullable AudioPlace takeUnseenAudio() {
        boolean drawn = drawnSince;
        drawnSince = false;
        return drawn ? null : audioPlace;
    }

    /** このセッションの公開のビュー（大きさ・描画・入力・当たり・フレーム）。DOM は論理の側（{@link #post}）から触る。 */
    public View view() {
        return view;
    }

    public String sessionId() {
        return sessionId;
    }

    // ------------------------------------------------------------------
    // 論理の側の列
    // ------------------------------------------------------------------

    /** 論理の側で {@code task} を動かす（入れた順。Minecraft のスレッド・ネットワーク・API から DOM とビューを触る口）。 */
    public void post(Runnable task) {
        logicJob(() -> {
            inView(task);
            copyFields();
        });
    }

    /** 休んでいたビューの時計を合わせてから、{@code job} を動かす。 */
    private void logicJob(Runnable job) {
        long asked = work.now();
        loop.post(() -> {
            work.end(WorkPart.TURN, "", asked);
            catchUp();
            work.timed(WorkPart.JOB, job).run();
            pace.touch();
        });
    }

    /** 次のフレームで論理の側を動かす（列を通さずに変えたもの。どのスレッドからでもよい）。 */
    void touch() { pace.touch(); }

    /**
     * 休んでいたビューの時計を、今へ進める（論理の側。仕事の前）。止まった時計のまま {@code setTimeout} を登録すると、休んでいた時間だけ早く動く。
     * 休んでいるビューには溜まった仕事が無いので、ほとんど何もしない。
     */
    private void catchUp() {
        if (resting) tick();
    }

    /** 仕事が変えたかもしれない欄の値と入力の状態をコピーする（論理の側。仕事のマイクロタスクが済んだ後）。 */
    private void copyFields() {
        inView(() -> {
            fields.copy(view.window().getDocument());
            inputState = InputState.of(view.input());
        });
    }

    private volatile InputState inputState = new InputState();

    /** フォーカス・つかんでいる要素・編集の状態（論理の側が処理し終えた所まで。どのスレッドからでもよい）。 */
    public InputState inputState() { return loop.onLogicThread() ? InputState.of(view.input()) : inputState; }

    /** まだ始まっていない論理の仕事の数。 */
    int pendingLogic() { return loop.pending(); }

    /** 論理の側で {@code task} を動かす: 論理の側の上からならそのまま、ほかのスレッドからなら入れて順に動かす。 */
    public void onLogic(Runnable task) {
        if (loop.onLogicThread()) task.run();
        else post(task);
    }

    /** 今のスレッドがこのセッションの論理の側か。 */
    public boolean onLogicThread() { return loop.onLogicThread(); }

    /**
     * 論理の側の答え（すぐ答えられなければ {@code fromFrame}。確定したフレームから答える）。{@code fromFrame} は、「無い」「空」と区別の付く
     * 答えにする（EF1-13。前の答えでよければ {@link #answerOrLast}）。
     */
    public <T> T answer(Supplier<T> logic, Supplier<T> fromFrame) {
        if (loop.onLogicThread()) return logic.get();
        return loop.answer(() -> {
            stats.answeredHere();
            Object[] out = new Object[1];
            boolean[] ran = new boolean[1];
            inView(() -> {
                out[0] = logic.get();
                ran[0] = true;
            });
            @SuppressWarnings("unchecked") T t = ran[0] ? (T) out[0] : fromFrame.get();
            return t;
        }, fromFrame);
    }

    /** {@code task} を、論理の側が空いていればここで済ませ（続けて動く、ビューの次の仕事まで）、塞がっていれば列に入れる。 */
    void postOrRun(Runnable task) {
        if (loop.onLogicThread()) {
            task.run();
            return;
        }
        boolean done = loop.answer(() -> {
            stats.answeredHere();
            boolean[] ran = new boolean[1];
            work.timed(WorkPart.JOB, () -> inView(() -> {
                task.run();
                ran[0] = true;
            })).run();
            return ran[0];
        }, () -> false);
        if (!done) post(task);
    }

    /**
     * 見えているフレームのコピー（論理の側を待たない）: 最後に確定したものを、描いた時刻の姿勢で。描いたのが前のフレームなら、確定したもの。
     * 追加の出力（画面とワールドの両方に出す・開いたまま GUI の倍率を変えた）に描いても {@code drawn} は進まず、ページを入れ替えた直後は前のページのまま。
     */
    public java.util.Optional<FrameSnapshot> shownFrame() {
        java.util.Optional<FrameSnapshot> latest = view.frames().committed();
        return view.frames().drawn()
                .filter(d -> latest.isEmpty() || d.frameNumber() == latest.get().frameNumber() && d.documentGeneration() == latest.get().documentGeneration())
                .or(() -> latest);
    }

    /**
     * 何度も聞く問いの答え。同じ {@code key} は、いつも同じ問い。初めて聞いたときだけここで答え、聞き続けている間は、論理の側がフレームを
     * 確定するたびに答え直したものを返す（{@link LastAnswers}）。塞がっていれば前の答え、この文書でまだ答えていなければ null。
     */
    public <T> @org.jetbrains.annotations.Nullable T answerOrLast(Object key, Supplier<T> logic) {
        if (loop.onLogicThread()) return logic.get();
        if (!lastAnswers.ask(key)) answer(() -> {
            lastAnswers.answer(key, logic);
            return null;
        }, () -> null);
        @SuppressWarnings("unchecked") T value = (T) lastAnswers.last(key);
        return value;
    }

    /**
     * 欄 {@code id} の値（ほかの要素は {@code value} 属性か中の文字）。論理の側が塞がっていれば最後にコピーした値で、列で待っている入力は
     * まだ入っていない（確かな値は {@link #readFieldValue}）。空の欄は空文字、読める値が無ければ null。
     */
    public @org.jetbrains.annotations.Nullable String fieldValue(String id) {
        String copied = loop.onLogicThread() ? null : fields.last(id); // 欄は、仕事のたびにコピーしてある
        return copied != null ? copied : answerOrLast("value:" + id, () -> FieldValues.valueOf(element(id)));
    }

    /**
     * 欄 {@code id} の値を、先に頼んだ入力と変更を全て済ませてから読み、{@code receiver} へ Minecraft のスレッドで 1 度だけ渡す。要素が無い・
     * 読む前にセッションを閉じたときは null。
     */
    public void readFieldValue(String id, Consumer<@org.jetbrains.annotations.Nullable String> receiver) {
        String[] value = new String[1];
        Runnable tell = () -> ClientLogicThreads.toGame(() -> receiver.accept(value[0]));
        Runnable read = () -> view.post(w -> value[0] = FieldValues.valueOf(element(id))).whenComplete((v, e) -> {
            if (e != null && !(e instanceof java.util.concurrent.CancellationException)) {
                com.nishiyu.enderframelib.EnderFrameLib.LOGGER.error("[EnderFrameLib] session '{}' could not read field '{}'", sessionId, id, e);
            }
            tell.run();
        });
        if (loop.onLogicThread()) read.run();
        else loop.post(read, tell);
    }

    /**
     * 先に頼んだ仕事（入力など）を全て済ませた後のページについて、{@code question} の答え（論理の側で答える）。答える前にセッションを閉じたら取り消しに
     * なり、{@code question} が失敗したら、その例外で終わる。
     */
    public <T> java.util.concurrent.CompletableFuture<T> ask(Supplier<T> question) {
        var answer = new java.util.concurrent.CompletableFuture<T>();
        Runnable read = () -> view.post(w -> answer.complete(question.get())).whenComplete((v, e) -> {
            if (e instanceof java.util.concurrent.CancellationException) answer.cancel(false);
            else if (e != null) answer.completeExceptionally(e);
        });
        if (loop.onLogicThread()) read.run();
        else loop.post(read, () -> answer.cancel(false));
        return answer;
    }

    /** 手前にあるか: 照準が当たっている（tick ごとに移動が届く）・入力したばかり・開いている画面と HUD として出ている。 */
    public boolean inUse(double now) { return now - inputAt < IN_USE_MS; }

    /** 今、手前にある（{@link #inUse}。入力は届けない）。 */
    public void stillInUse() { inputAt = ClientFrameClock.now(); }

    private static final double IN_USE_MS = 1000;
    private volatile double inputAt = Double.NEGATIVE_INFINITY;

    /** 入力を順にビューへ渡す。返事が要らないので、描画のスレッドでは動かさず、いつも列に入れる（EF3-11）。 */
    public void send(HostInput... inputs) { send(result -> {}, inputs); }

    private void send(Consumer<@Nullable InputResult> late, HostInput... inputs) {
        inputAt = ClientFrameClock.now();
        pace.touch(); // 列が進むのを待たず、このフレームのうちに組み直しを頼む
        if (loop.onLogicThread()) for (HostInput e : inputs) view.input().dispatch(e); // ビューの仕事の中から: 今の仕事の後に処理する
        else logicJob(() -> late.accept(give(inputs)));
    }

    /**
     * 入力を順にビューへ渡し、最後の 1 つの結果を返す（ホストのスレッドから）。論理の側が空いていればその場で処理し、塞がっているか、前の入力の
     * 知らせがまだ Minecraft に着いていなければ、列に入れて {@code fromFrame}（確定したフレームからの答え）を返し、処理した後の結果を {@code late} へ
     * 渡す（論理の側。結果がまだ無ければ null）。
     */
    InputResult dispatch(Supplier<InputResult> fromFrame, Consumer<@Nullable InputResult> late, HostInput... inputs) {
        inputAt = ClientFrameClock.now();
        InputResult[] out = new InputResult[1];
        boolean ran = !loop.onLogicThread() && loop.act(() -> {
            stats.answeredHere();
            catchUp();
            out[0] = work.timed(WorkPart.JOB, "", () -> give(inputs));
            pace.touch();
            return true;
        }, () -> false);
        if (!ran) send(late, inputs);
        return out[0] != null ? out[0] : fromFrame.get();
    }

    private InputResult give(HostInput... inputs) {
        InputResult last = null;
        for (HostInput e : inputs) last = view.input().dispatch(e).toCompletableFuture().getNow(null);
        copyFields();
        return last;
    }

    /** ビューの論理の側の仕事として {@code task} を動かす（ビューの文脈・文書のマイクロタスクの checkpoint。閉じたビューでは動かない）。 */
    private void inView(Runnable task) {
        view.post(w -> task.run()).whenComplete((v, e) -> {
            if (e != null && !(e instanceof java.util.concurrent.CancellationException)) {
                broke("", e);
            }
        });
    }

    // ------------------------------------------------------------------
    // フレーム
    // ------------------------------------------------------------------

    /** 論理の側が最後に確定したフレームと事実（描画の側の口）。 */
    public SessionFrame frame() {
        return frame;
    }

    /** ビューの時刻（最後にビューへ渡したゲームの時刻）。 */
    public double nowMs() {
        return nowMs;
    }

    /**
     * Minecraft の描画の合図ごと（EF3-1）: 論理のフレームが要るときだけ頼む。
     *
     * @param env テンプレート変数の値（使うページがあるときだけ呼ぶ）
     */
    void beginFrame(double now, Supplier<Map<String, String>> env) {
        if (steered) return;
        loop.runForGame();
        pace.frame(now, frame.hasScene(), keepsRunning());
        ask(now, env);
    }

    /**
     * このフレームで描く（描く側が、描く前に呼ぶ）。見えなかったページと、フレームが始まってから変わったページの論理のフレームを、次のフレームを待たずに
     * 頼む。描く側は待たないので、見えなかったページの新しい絵は次のフレームから出る。
     */
    public void seen() { seenAt(ClientFrameClock.now()); }

    void seenAt(double now) {
        pace.seen(now);
        if (pace.touched()) ask(now, ClientLocalEnvProvider::captureCurrentEnv);
    }

    /**
     * 面を描く（全ての面が通る所から呼ぶ）。次に描き直すのは {@code everyMs} 後（0 なら毎フレーム）なので、論理の側もその間隔で動かす。
     * 先に {@link #seen} を呼び忘れた面も、ここで見えていることになる（隠れていたページが動き出すのは次のフレーム）。
     */
    public void drawn(double now, int everyMs) {
        pace.seen(now);
        pace.drawn(everyMs);
    }

    boolean touched() { return pace.touched(); }

    private void ask(double now, Supplier<Map<String, String>> env) {
        Map<String, String> values = !pace.hidden() && bindings.wantsEnv(now) ? env.get() : null;
        until = Math.min(loop.answer(view::untilNextFrameMs, () -> until), liveContent.untilNext(nowMs)); // 列の番を取って聞く（{@link InputState} と同じ理由）。塞がっていれば前の答え
        if (values != null || pace.due(now, nowMs, until, live)) {
            requestTick(now, values);
            return;
        }
        tickAt = now;
        resting = pace.idle(now, nowMs, until, live);
    }

    /** 次に論理のフレームが要るまでの時間の、最後の答え（Minecraft のスレッド）。 */
    private double until;

    boolean keepsRunning() { return runsWhenHidden || screenRunsWhenHidden; }

    private volatile boolean steered;

    /**
     * 画面に出さず、開いた側が動かすページにする（DevTools のページの試験。中身を入れる前に呼ぶ。EF13-4）。時刻は {@link #stepTo} だけが進める。ページの外には
     * 触らない: サーバーへの動作は持ち主が受け、チャンネルは購読せず、クリップボードと残した値はそのページだけのもので、音も鳴らさない。
     */
    public void steer() {
        steered = true;
        input.viewCreated();
        if (scripts != null) scripts.keepNothing();
    }

    public boolean steered() { return steered; }

    /** 時刻で動く Minecraft の中身（回る 3D など）があるか。ビューは知らないので、休んでよいかは、ビューとこれの両方で決まる。 */
    public boolean moves() { return live; }

    /**
     * {@link #steer} したページの、時刻 {@code now} の 1 フレーム（Minecraft のスレッド）。終えたら（先に頼んだ仕事も）、答えが届く。
     */
    public java.util.concurrent.CompletableFuture<Void> stepTo(double now, Map<String, String> env) {
        requestTick(now, env);
        return loop.caughtUp();
    }

    /** 見えない間も、見えているときと同じに動かすか（クライアントの MOD が決める）。 */
    public void runsWhenHidden(boolean runs) { runsWhenHidden = runs; }

    /** {@link #runsWhenHidden} と同じ（映しているブロックの画面が、描くたびに決める）。 */
    public void screenRunsWhenHidden(boolean runs) { screenRunsWhenHidden = runs; }

    /**
     * 次のフレームを論理の側に頼む（溜まった頼みは 1 回の {@link #tick} にまとめる）。{@code timestampMs} は
     * ゲームの時刻（{@code requestAnimationFrame} とタイマーの時刻）。
     */
    void requestTick(double timestampMs, Map<String, String> env) {
        loop.runForGame();
        tickAt = timestampMs;
        if (env != null) this.env = env;
        if (!tickQueued.compareAndSet(false, true)) return;
        long asked = work.now();
        loop.post(() -> {
            work.end(WorkPart.TURN, "", asked);
            if (tickQueued.get()) tick(); // 先に並んだ仕事が、もう動かしていれば要らない（catchUp）
        });
    }

    /**
     * Minecraft のスレッドが今テンプレート変数をコピーして渡すべきか（文書が変数を使っていないと分かっていればコピーしない。コピーするのは 100 ms に
     * 1 回まで）。論理の側が書く欄を読むだけの見込みで、外れても次のフレームで直る。
     */
    boolean wantsEnv(double nowMs) {
        return bindings.wantsEnv(nowMs);
    }

    /** Minecraft のスレッドが最後にコピーしたテンプレート変数の値（まだ無ければ null）。 */
    public Map<String, String> env() { return env; }

    /**
     * 1 フレームの論理の側（列の上。ビューの仕事の外）: テンプレート変数をコピーし、ビューの論理の 1 フレーム（{@code requestAnimationFrame}・
     * タイマー・組み立て・確定）を進め、描画の側へ事実を公開する。
     */
    private void tick() {
        long from = work.start(WorkPart.FRAME);
        tickQueued.set(false);
        pace.take();
        resting = false;
        stats.logicFrame();
        double at = tickAt;
        nowMs = at;
        boolean shown = !pace.hidden();
        if (visible != shown) view.setVisible(shown);
        visible = shown;
        inView(() -> {
            tickTemplateVariables();
            if (shown) live = liveContent.invalidate(view, view.window().getDocument(), at); // 時刻で動く Minecraft の中身を描き直させる
        });
        view.stepLogic(at);
        inView(() -> publish(view.width(), view.height()));
        finished++;
        work.end(WorkPart.FRAME, "", from);
    }

    private volatile long finished;

    /**
     * 終えた論理のフレームの数。論理の側の仕事の中で読んだ数より増えていれば、{@link #frame} は、その仕事の後のページ（ページが変わらなければ、フレームの
     * 番号は進まない）。
     */
    public long finished() { return finished; }

    /** 確定したフレームと描画の側の事実を公開する（論理の側）。{@code width × height} は、フレームを組んだときの大きさ。 */
    private void publish(int width, int height) {
        input.framed(width, height);
        FrameSnapshot committed = view.frames().committed().orElse(null);
        var doc = view.window().getDocument();
        liveContent.settled(doc, !pace.hidden());
        List<SessionFrame.Ghost> ghostList = new ArrayList<>();
        ghosts.forEach(doc, (el, item) -> ghostList.add(new SessionFrame.Ghost(view.elements().handle(el), item)));
        List<Element> mounted = mounts.elements(doc);
        if (mounts.version() != mountsVersion) { // 印の要素が出入りしたときだけハンドルを作り直す
            mountsVersion = mounts.version();
            List<ElementHandle> handles = new ArrayList<>(mounted.size());
            for (Element el : mounted) handles.add(view.elements().handle(el));
            mountHandles = List.copyOf(handles);
        }
        InputState now = InputState.of(view.input());
        inputState = now;
        FocusInfo focus = now.focus();
        SessionFrame next = new SessionFrame(committed, width, height, mountHandles, List.copyOf(ghostList), menuSlots(doc), now.editing(),
                !videos.elements(doc).isEmpty(), doc != null && doc.getDocumentElement() != null ? view.elements().handle(doc.getDocumentElement()) : null,
                narrating && doc != null ? speech(doc, focus) : null);
        if (!next.equals(frame)) frame = next; // 同じ事実なら前の値を保つ（描画の側は同じフレームを読み続ける）
        fields.copy(doc);
        lastAnswers.refresh();
    }

    /**
     * 確定したフレームに、読み上げるもの（{@link SessionFrame#speech}）を載せるか。画面が、ナレーターを使う間だけ頼む（使わない人のページでは、文書を
     * 読まない）。
     */
    public void narrate(boolean on) {
        if (narrating == on) return;
        narrating = on;
        post(() -> inView(() -> publish(frame.width(), frame.height())));
    }

    private volatile boolean narrating;

    private PageSpeech speech(io.github.bulixengine.web.Document doc, @Nullable FocusInfo focus) {
        return PageSpeech.of(doc, focus == null ? null : view.elements().resolve(focus.element()).orElse(null), focus == null ? null : focus.element(), input);
    }

    /** ページにあるメニューの枠（{@code data-slot}、または {@code <slot>} の {@code index}・{@code id}。番号でないものは除く）。 */
    private List<SessionFrame.MenuSlot> menuSlots(io.github.bulixengine.web.Document doc) {
        List<SessionFrame.MenuSlot> out = new ArrayList<>();
        for (Element el : menuSlots.elements(doc)) {
            String index = el.getAttribute(el.hasAttribute("data-slot") ? "data-slot" : el.hasAttribute("index") ? "index" : "id");
            try {
                if (index != null) out.add(new SessionFrame.MenuSlot(view.elements().handle(el), Integer.parseInt(index.trim())));
            } catch (NumberFormatException ignored) {
                // 番号でない枠は置かない
            }
        }
        return List.copyOf(out);
    }

    /**
     * 画面をこのセッションに結ぶ（論理の側。{@link ClientWebManager#initOrBindSession}）: サーバーのページがあれば大きさだけ合わせて使う。
     * なければ {@code html} を読む。{@code html} も無ければ、手元の文書やテンプレートはそのまま使い（{@code forceReload} なら、テンプレートは
     * 読み直す）、何も無ければサーバーのページを待つ。
     *
     * @param file {@code html} を読んだファイル（Java が作ったものなら null）
     */
    void bind(@Nullable SourcedText html, @Nullable Supplier<String> file, int w, int h, boolean forceReload, boolean existed) {
        if (existed) sync.markExplicitSize();
        if (!forceReload && existed && html != null && html.equals(localHtml)) {
            // 同じページをもう読んでいる（クライアント API の open の後に画面の init が結ぶ）: 読み直すと Java でつないだリスナーと DOM の状態が消える
            requestResize(w, h);
            view.requestFrame();
            return;
        }
        if (!forceReload && existed && kind == SessionKind.SERVER && hasDocument()) {
            requestResize(w, h);
            view.requestFrame();
            return;
        }
        if (html != null && !html.isEmpty()) {
            loadLocalHtml(html, file, w, h);
            return;
        }
        // テンプレートの文書は開いたパケットが、手元の文書は読み込んだ側が入れる（サーバーのページを待つ種類に変えない。EF2-15）
        if (kind == SessionKind.TEMPLATE || kind == SessionKind.LOCAL && hasDocument()) {
            if (forceReload) readAgain();
            requestResize(w, h);
            view.requestFrame();
            return;
        }
        sync.markExplicitSize();
        kind = SessionKind.SERVER;
        requestSyncIfEmpty();
        if (!hasDocument()) return;
        if (forceReload) readAgain();
        requestResize(w, h);
    }

    /**
     * MOD が文書を入れたか（読み込み・テンプレート・サーバーのページ）。ビューは作ったときから空の文書を持つので、セッションが覚える
     * （{@link #documentLoaded}）。文書は {@link #dom()}。
     */
    public boolean hasDocument() { return documentLoaded; }

    /** サーバーのページを今の文書に映した。閉じるまで戻さない（文書の差し替えでも入れた後の状態のまま）。 */
    void documentLoaded() {
        loaded(null, null);
    }

    private void loaded(@Nullable SourcedText local, @Nullable ClientTemplate from) {
        localHtml = local;
        template = from;
        markDocumentLoaded();
    }

    private void markDocumentLoaded() {
        documentLoaded = true;
        documentVersion++; // 書くのは論理の側だけ
        work.loaded();
    }

    /** 文書を入れた回数（描けなかった面が、文書の差し替えを知って試し直す）。どのスレッドから読んでもよい。 */
    public int documentVersion() {
        return documentVersion;
    }

    private volatile int documentVersion;
    private volatile boolean documentLoaded;
    /** 今の文書にした HTML かテンプレート（同じページを読み直さないため。他の経路で文書を替えたら null）。 */
    private @Nullable SourcedText localHtml;
    private @Nullable ClientTemplate template;

    /** 公開の DOM の文書（論理の側）。 */
    public io.github.bulixengine.web.Document dom() {
        return view.window().getDocument();
    }

    /** ID が {@code id} の要素（無ければ null。論理の側。公開の DOM）。 */
    public Element element(String id) {
        return id == null || id.isEmpty() ? null : dom().getElementById(id);
    }

    /** 文書がまだ無く、サーバーへページを頼んでよければ頼む（論理の側。送るのは Minecraft のスレッド）。 */
    void requestSyncIfEmpty() {
        if (steered || hasDocument() || !sync.shouldRequestSync()) return;
        sync.request();
    }

    /**
     * 描く前の論理の側の準備のうち、このセッションの分（M4-6b）: テンプレート変数を環境（プレイヤーの位置など）から更新する。文書がテンプレート
     * 変数を使っていないと分かっていれば何もしない。
     */
    void tickTemplateVariables() {
        bindings.tickVariables(env, nowMs);
    }

    // ------------------------------------------------------------------
    // 文書の寿命（公開の寿命の知らせ。論理の側）→ Minecraft 側の実装
    // ------------------------------------------------------------------

    private final class DocumentHooks implements ViewLifecycleListener {
        @Override
        public void onDocumentAttached(io.github.bulixengine.web.Document document) {
            sync.documentReplaced();
            elements.attach(document); // 上限を超えた要素を、ほかの見張りより先に外す
            input.attach(document);
            bindings.attach(document);
            sync.documentReady();
        }

        @Override
        public void onDocumentDetached(io.github.bulixengine.web.Document document) {
            onClose();
        }
    }

    /** ビューが文書を外した（文書の状態は全て捨てた。次の文書の前とビューを閉じるとき）: Minecraft 側の状態も捨てる。 */
    private void onClose() {
        if (scripts != null) scripts.closed();
        scenes.clear();
        bindings.clear();
        fields.clear();
        inputState = new InputState();
        lastAnswers.clear();
        hud.clear();
        // ストア（stateStore）の結びと見張りは画面のもの。文書の入れ替えでは消さず、画面が読み直すときと閉じるときに消す（EF2-2）
    }

    /**
     * 閉じる（待たない。どのスレッドからでもよい）: 残りの仕事を捨て、動いている仕事が終わってから、Minecraft の描画スレッドでビューを閉じる
     * （GPU の資源をホストの文脈で放す。{@link SessionLoop#close}）。
     */
    void close() {
        loop.close(view::close);
        PageOwner owner = this.owner;
        if (owner != null) ClientLogicThreads.toGame(() -> owner.closed(this));
    }

    // ------------------------------------------------------------------
    // Minecraft 側だけが持つ状態
    // ------------------------------------------------------------------

    /** 文書の MOD の束縛（論理の側）。 */
    SessionBindings bindings() {
        return bindings;
    }

    /** このセッションの値のストア。画面の {@code state()} も、ここを指す。 */
    public ReactiveStateStore stateStore() {
        return stateStore;
    }

    /** サーバーの UI との同期（{@link ServerSync}）。 */
    public ServerSync sync() {
        return sync;
    }

    /** このセッションの入力処理（S4: ホストごとの座標変換の先にある唯一の入口）。 */
    public SessionInput input() {
        return input;
    }

    public Map<String, WebSceneContext> scenes() {
        return scenes;
    }

    /** HUD か追跡表示としての状態。 */
    public SessionHud hud() { return hud; }

    /** Java が渡した HTML を文書にする（論理の側。画面の大きさはクライアントが決める）。どこから来たかは分からない（{@link SourcedText#unknown}）。 */
    public void loadLocalHtml(String html, int width, int height) {
        loadLocalHtml(SourcedText.unknown(html), null, width, height);
    }

    /** @param file {@code html} を読んだファイル（Java が作ったものなら null） */
    public void loadLocalHtml(SourcedText html, @Nullable Supplier<String> file, int width, int height) {
        kind = SessionKind.LOCAL;
        sync.markExplicitSize();
        requestResize(width, height);
        loaded(html, null);
        load(html, file);
    }

    /**
     * テンプレートを文書にする（論理の側。サーバーは状態だけを送り、文書はクライアント所有。大きさは 0 以下なら今の大きさ）。
     * 文書は次の {@code stepLogic} で入る（{@code view.load}。M6f-7E で解析済みの木のコピーをやめた）。
     */
    public void loadTemplate(ClientTemplate next, int width, int height) {
        kind = SessionKind.TEMPLATE;
        if (width > 0 && height > 0) requestResize(width, height);
        loaded(null, next);
        load(next.page(), next.file());
    }

    /**
     * {@code page} を文書にする。文書が入れ替わるのはビューの次の仕事なので、出どころ（{@link #origin}）も、そこで一緒に替える（先に替えると、続けて
     * 2 つ読んだときに、サーバーのページを手元のページとして解析する）。
     */
    private void load(SourcedText page, @Nullable Supplier<String> file) {
        view.load(page.text(), html -> {
            files.opened(file, page);
            if (scripts != null) scripts.opened(page);
            return html;
        });
    }

    /** 空の文書に替える（論理の側。{@link ServerSync} が、サーバーのページを新しい文書に映す）。 */
    void loadNothing() { load(SourcedText.NONE, null); }

    /** テンプレートを引く（無ければ null）。 */
    public @Nullable ClientTemplate readTemplate(String id) { return work.timed(WorkPart.FILE, id, () -> ClientTemplateManager.getTemplate(id)); }

    /** テンプレート {@code other} を、もう文書にしているか（論理の側）。 */
    boolean showsTemplate(ClientTemplate other) {
        return template != null && template.page().equals(other.page());
    }

    /**
     * ページを初めから作り直す（論理の側）。テンプレートなら引き直し（引けなければ今のページのまま）、サーバーのページならサーバーに頼む。サーバーの値は残る。
     * Java が渡した HTML は、渡した側がつないだ受け手が消えるので、そのまま。
     */
    public void readAgain() {
        if (kind == SessionKind.SERVER && !steered) sync.readAgain();
        ClientTemplate next = template != null ? readTemplate(template.templateId()) : null;
        if (next != null) loadTemplate(next, 0, 0);
    }

    /**
     * 画面の大きさを {@code width × height}（CSS px）にする（以後はクライアントが大きさを決める）。大きさを変えるのは描画の側（GPU の
     * 描画器を作り直す）なので、Minecraft のスレッドへ渡す。
     */
    public void requestResize(int width, int height) {
        requestResize(width, height, dpr);
    }

    /** 文書の大きさ（CSS px）と細かさを利用者が決めた値にする（サーバーの大きさで上書きしない）。 */
    public void requestResize(int width, int height, float dpr) {
        if (width <= 0 || height <= 0) return;
        sync.markExplicitSize();
        resize(width, height, dpr);
    }

    /** ビューの細かさ（最後に頼んだ値）。 */
    public float devicePixelRatio() {
        return dpr;
    }

    /**
     * 大きさと細かさを変える（Minecraft のスレッドか、論理の側で。変わらなければ何もしない）。ビューの大きさは描画の側で変える（HostGpu の約束）ので、
     * 列の順番が来たら Minecraft のスレッドが当てる。ページが塞がっていなければ、すぐに変わる。
     */
    public void resize(int width, int height, float dpr) {
        if (width <= 0 || height <= 0 || !(dpr > 0f)) return;
        this.dpr = dpr;
        PageSize next = new PageSize(width, height, dpr);
        if (pendingSize.get() == null && hasSize(next)) return;
        if (pendingSize.getAndSet(next) == null) loop.postToGame(this::applyPendingSize);
    }

    private boolean hasSize(PageSize size) { return view.width() == size.width() && view.height() == size.height() && viewDpr == size.dpr(); }

    /** 文書の幅（CSS px。頼んでまだビューへ当てていない大きさがあればその値）。 */
    public int width() {
        PageSize p = pendingSize.get();
        return p != null ? p.width() : view.width();
    }

    /** 文書の高さ（CSS px。{@link #width} と同じ）。 */
    public int height() {
        PageSize p = pendingSize.get();
        return p != null ? p.height() : view.height();
    }

    /** 頼まれた大きさ・細かさ（まだ当てていなければ）。 */
    private final java.util.concurrent.atomic.AtomicReference<PageSize> pendingSize = new java.util.concurrent.atomic.AtomicReference<>();

    /** 頼まれた大きさを当てる（Minecraft のスレッド。列の番を取って、ビューの仕事の外で）。同じ大きさ・細かさなら何もしない（描画器を作り直さない）。 */
    private void applyPendingSize() {
        PageSize p = pendingSize.getAndSet(null);
        if (p == null || view.isClosed() || hasSize(p)) return;
        viewDpr = p.dpr();
        work.timed(WorkPart.JOB, () -> view.resize(p.width(), p.height(), p.dpr())).run();
        pace.touch();
        stats.rebuilt();
    }
}
