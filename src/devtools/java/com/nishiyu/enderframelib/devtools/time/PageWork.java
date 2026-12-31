package com.nishiyu.enderframelib.devtools.time;

import com.nishiyu.enderframelib.client.HostStageTimes;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.WorkListener;
import com.nishiyu.enderframelib.client.WorkPart;
import io.github.bulixengine.host.View;
import io.github.bulixengine.inspect.Inspector;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * ページ 1 枚の時間を集める（EF13-5）: 開くまでと、出ている間。作ってから {@link #stop} までの間だけ、ページの仕事と、エンジンの段を測る。集める手間は、測った時間に
 * 入らない。仕事はどのスレッドからも届く。
 */
public final class PageWork implements WorkListener {
    /** 覚えておく、線を越えた仕事の数。 */
    static final int KEPT_SLOW = 5;
    /** 1 度の「開くまで」で覚える仕事と画像の数（溢れた分は、ほかの時間になる）。 */
    private static final int MOST_WORKS = 5000, MOST_IMAGES = 200;
    /** 組み終わってからこの時間のうちに描かれなければ、見えない所で開いたページとみなす。 */
    private static final long UNSEEN_NS = 1_000_000_000L;

    /** 順番の待ちが、続けて始まった仕事のものだと見る長さ。 */
    private static final long SOON_NS = 1_000_000;

    /** 今している仕事。 */
    private static final class Running {
        final EngineStages before;
        /** 始める前の、順番の待ち（待っていなければ null）。 */
        final @Nullable PageSplit.Work turn;
        /** 待ち始めたか、始めた時刻。 */
        final long begun;
        final List<PageSplit.Work> inside = new ArrayList<>();
        /** この間に文書を替えた時刻（替えていなければ 0）。 */
        long loaded;

        Running(EngineStages before, @Nullable PageSplit.Work turn) {
            this.before = before;
            this.turn = turn;
            begun = turn == null ? System.nanoTime() : turn.from();
        }
    }

    /** 開いている途中か、開き終えたページ（時刻は {@link System#nanoTime}。まだなら 0）。 */
    private static final class Opening {
        long asked, loaded, ready, shown;
        final List<PageSplit.Work> works = new ArrayList<>();
        final List<PageSplit.Work> images = new ArrayList<>();

        Opening(long asked) { this.asked = asked; }

        void add(PageSplit.Work work) { if (works.size() < MOST_WORKS) works.add(work); }
    }

    /** 1 つの種類の仕事の合計。 */
    private static final class Lane {
        int count;
        double ms, most;
        final PageTimes.Sums sums = new PageTimes.Sums();
    }

    private final SessionContext session;
    /** 論理の仕事をしているスレッドと、その仕事・終わったばかりの待ち（ページを結ぶのと大きさを変えるのは、Minecraft のスレッドのこともある）。 */
    private final Map<Thread, Running> logic = new HashMap<>();
    private final Map<Thread, PageSplit.Work> turns = new HashMap<>();
    /** 描いているスレッドと、その仕事。 */
    private @Nullable Thread drawer;
    private @Nullable Running drawing;
    /** GPU の時間（描画のスレッドだけ。初めに描くときに作り、測れない所なら作らない）。 */
    private @Nullable GpuClock gpu;
    private boolean gpuAsked;
    /** 最後に論理の仕事が終わった時刻と、そのときのエンジンの段。ビューの仕事は 1 度に 1 つなので、これより前から始まっていた仕事は、待っていた。 */
    private long freed;
    private EngineStages counted = EngineStages.NONE;
    private boolean askedServer;
    private @Nullable Opening opening;
    /** {@link #opening} が、頼まれただけでページを替えずに終わったら、戻す物。 */
    private @Nullable Opening before;

    private Map<WorkPart, Lane> lanes = new EnumMap<>(WorkPart.class);
    private final Deque<PageTimes.Slow> slow = new ArrayDeque<>();
    private int slowAll;
    private long since = System.nanoTime();

    /** 測り始める。 */
    public PageWork(SessionContext session) {
        this.session = session;
        session.work().listen(this);
    }

    /** 測るのをやめる。エンジンの計測は、{@code /ef dev profile} が使っていなければ止める。 */
    public void stop() {
        session.work().stop(this);
        if (gpu != null) gpu.close();
        gpu = null;
        View view = session.view();
        if (view != null && !view.isClosed() && !HostStageTimes.GAME.enabled()) Inspector.of(view).profile(false);
    }

    // ------------------------------------------------------------------ 届いた

    private EngineStages engine() {
        View view = session.view(); // ビューを作る前からも届く
        return view == null || view.isClosed() ? EngineStages.NONE : EngineStages.of(view);
    }

    @Override
    public synchronized void asked(long at) {
        if (opening != null && opening.ready == 0) {
            opening.asked = Math.min(opening.asked, at);
            return;
        }
        before = opening;
        opening = new Opening(at);
    }

    @Override
    public synchronized void loaded(long at) {
        Running in = logic.get(Thread.currentThread());
        if (opening == null || opening.ready != 0) { // 頼まれずに替えた（Java が別の HTML を入れた）: 今の仕事の初めから
            opening = new Opening(in == null ? at : in.begun);
            if (in != null && in.turn != null) opening.add(in.turn);
        }
        opening.loaded = at;
        if (in != null) in.loaded = at;
    }

    @Override
    public void starts(WorkPart part) {
        switch (part) {
            case FRAME, JOB -> {
                EngineStages now = engine();
                synchronized (this) {
                    PageSplit.Work turn = turns.remove(Thread.currentThread());
                    logic.put(Thread.currentThread(), new Running(now, turn != null && System.nanoTime() - turn.until() < SOON_NS ? turn : null));
                }
            }
            case DRAW -> {
                if (!gpuAsked) gpu = GpuClock.here();
                gpuAsked = true;
                if (gpu != null) gpu.starts();
                synchronized (this) {
                    drawer = Thread.currentThread();
                    drawing = new Running(EngineStages.NONE, null);
                }
            }
            case SERVER -> { synchronized (this) { askedServer = true; } }
            default -> { }
        }
    }

    @Override
    public void ended(WorkPart part, String what, long from, long until) {
        if (part == WorkPart.DRAW && gpu != null) gpu.ended();
        EngineStages now = part == WorkPart.FRAME || part == WorkPart.JOB ? engine() : EngineStages.NONE;
        synchronized (this) {
            PageSplit.Work work = PageSplit.Work.of(part, what, from, until);
            switch (part) {
                case FRAME, JOB -> {
                    Running was = logic.remove(Thread.currentThread());
                    if (was == null) return;
                    boolean waited = freed > from;
                    logicEnded(part, was, waited ? Math.min(freed, until) : from, until, now.since(waited ? counted : was.before));
                    freed = until;
                    counted = now;
                }
                case DRAW -> {
                    Running was = drawing;
                    drawing = null;
                    if (was != null) ran(new PageSplit.Work(part, what, from, until, List.copyOf(was.inside), EngineStages.NONE));
                }
                case IMAGE -> { if (opening != null && from >= opening.asked && opening.images.size() < MOST_IMAGES) opening.images.add(work); }
                case TURN -> {
                    turns.put(Thread.currentThread(), work);
                    waited(work);
                }
                case SERVER -> {
                    askedServer = false;
                    waited(work);
                }
                default -> {
                    Running in = logic.getOrDefault(Thread.currentThread(), drawer == Thread.currentThread() ? drawing : null);
                    if (in == null) waited(work);
                    else if (in.inside.size() < MOST_WORKS) in.inside.add(work);
                }
            }
        }
    }

    /** 頼まれた仕事が文書を替えたら、その後は、新しいページを読んで組む時間（替えた後の、初めのフレームまでの仕事も）。 */
    private void logicEnded(WorkPart part, Running was, long from, long until, EngineStages engine) {
        if (part == WorkPart.JOB && was.loaded == 0 && opening != null && opening.loaded != 0 && opening.ready == 0) {
            waited(new PageSplit.Work(WorkPart.FRAME, "", from, until, List.copyOf(was.inside), engine));
            return;
        }
        if (part != WorkPart.JOB || was.loaded == 0) {
            ran(new PageSplit.Work(part, "", from, until, List.copyOf(was.inside), engine));
            return;
        }
        ran(new PageSplit.Work(part, "", from, was.loaded, was.inside.stream().filter(each -> each.from() < was.loaded).toList(), EngineStages.NONE));
        waited(new PageSplit.Work(WorkPart.FRAME, "", was.loaded, until, was.inside.stream().filter(each -> each.from() >= was.loaded).toList(), engine));
    }

    /** 論理の仕事でも描くのでもない物。 */
    private void waited(PageSplit.Work work) { if (opening != null && opening.ready == 0) opening.add(work); }

    /** 論理の仕事か、描き直しが 1 つ終わった。ページを開く分は、出ている間の数に入れない。 */
    private void ran(PageSplit.Work work) {
        if (opening != null && opening.shown == 0 && opens(opening, work)) return;
        double ms = work.length() / 1e6;
        List<PageSplit.Segment> split = PageSplit.of(work.from(), work.until(), List.of(work));
        Lane lane = lanes.computeIfAbsent(work.part(), part -> new Lane());
        lane.count++;
        lane.ms += ms;
        lane.most = Math.max(lane.most, ms);
        lane.sums.add(split);
        if (ms <= PageTimes.LINE_MS) return;
        slowAll++;
        slow.addFirst(new PageTimes.Slow(work.part(), ms, new PageTimes.Sums().add(split).longestFirst(1)));
        if (slow.size() > KEPT_SLOW) slow.removeLast();
    }

    private boolean opens(Opening of, PageSplit.Work work) {
        switch (work.part()) {
            case FRAME -> {
                if (of.ready != 0) return false;
                if (of.loaded != 0) { // 文書を替えた後に、初めて終わった
                    of.ready = work.until();
                    of.add(work);
                    return true;
                }
                if (session.hasDocument() && !askedServer) opening = before; // 頼まれたが、替える物が無かった
                return false; // 前のページのフレーム
            }
            case DRAW -> {
                if (of.ready == 0 || work.from() < of.ready) return false; // 前のページの絵
                boolean seen = work.from() - of.ready < UNSEEN_NS;
                of.shown = seen ? work.until() : of.ready;
                if (seen) of.add(work);
                return seen;
            }
            default -> {
                if (of.ready != 0) return false;
                of.add(work);
                return of.loaded != 0;
            }
        }
    }

    // ------------------------------------------------------------------ 答え

    /** 前に聞いてからの時間（秒）。 */
    public synchronized double seconds() { return (System.nanoTime() - since) / 1e9; }

    /** 集めた分の答え（Minecraft のスレッド）。出ている間の分は、次から数え直す（開くまでと、線を越えた仕事は残す）。 */
    public PageTimes take() {
        PageTimes.Gpu drawn = gpu == null ? new PageTimes.Gpu(0, 0) : gpu.take();
        synchronized (this) {
            List<PageTimes.Lane> done = lanes.entrySet().stream().map(each -> {
                Lane of = each.getValue();
                return new PageTimes.Lane(each.getKey(), of.count, of.ms / of.count, of.most, of.sums.longestFirst(of.count));
            }).toList();
            PageTimes times = new PageTimes(opening == null || opening.ready == 0 ? null : told(opening), seconds(), done,
                    drawn, List.copyOf(slow), slowAll);
            lanes = new EnumMap<>(WorkPart.class);
            since = System.nanoTime();
            return times;
        }
    }

    private static PageTimes.Opening told(Opening of) {
        boolean shown = of.shown > of.ready;
        long until = shown ? of.shown : of.ready;
        List<PageSplit.Segment> split = PageSplit.of(of.asked, until, of.works);
        return new PageTimes.Opening((until - of.asked) / 1e6, shown, split.stream().map(each -> new PageTimes.Span(each.stage(), (each.from() - of.asked) / 1e6, each.ms())).toList(),
                new PageTimes.Sums().add(split).stages(1), of.images.stream().map(each -> new PageTimes.Arrival(each.what(), (each.until() - of.asked) / 1e6)).toList());
    }
}
