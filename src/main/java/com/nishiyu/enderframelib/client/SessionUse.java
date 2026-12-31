package com.nishiyu.enderframelib.client;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * セッションを使っている側の記録（EF8-1）。使う側は借りて返し、画面が返したときに誰も使っていなければ、その場で閉じる。サーバーのページだけは
 * 少し待ってから閉じる（すぐ開き直した画面が、ページを取り直さずに済む。{@link ClientWebManager#closeUnused}）。
 */
public final class SessionUse {
    /** 誰も使っていないサーバーのページを閉じるまで（ミリ秒）。届いたページを画面や面が使い始めるまでの間も、この時間だけ待つ。 */
    public static final double GRACE_MS = 10_000;
    /** ワールドの面を最後に描いてから、見えなくなったとみなすまで（ミリ秒）。少し目を離しただけの面は閉じない。 */
    public static final double SURFACE_IDLE_MS = 120_000;

    private final Set<SessionUser> users = ConcurrentHashMap.newKeySet();
    /** ワールドの面を最後に描いた時刻（まだなら NaN）。 */
    private volatile double drawnAt = Double.NaN;
    /** 使う側がいないのを初めて見た時刻（いれば NaN）。 */
    private double unusedSince = Double.NaN;

    public void take(SessionUser user) { users.add(user); }

    public void giveBack(SessionUser user) { users.remove(user); }

    public boolean unused() { return users.isEmpty(); }

    /** ワールドの面として描いたか、見えない面の動画の音を鳴らした（描画のスレッド。そのたびに呼ぶ）。 */
    public void drawn(double now) { drawnAt = now; }

    /** ワールドの面として最後に使ってからの時間（使う側がいるか、まだ描いていなければ 0）。 */
    double unseenFor(double now) { return users.isEmpty() && !Double.isNaN(drawnAt) ? now - drawnAt : 0; }

    /** 誰も使わなくなって、待つ時間も過ぎたか（tick ごとに聞く）。 */
    boolean expired(double now) {
        if (now - drawnAt >= SURFACE_IDLE_MS) drawnAt = Double.NaN;
        if (!users.isEmpty() || !Double.isNaN(drawnAt)) {
            unusedSince = Double.NaN;
            return false;
        }
        if (Double.isNaN(unusedSince)) unusedSince = now;
        return now - unusedSince >= GRACE_MS;
    }
}
