package com.nishiyu.enderframelib.client;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * セッションを使っている側の記録（EF8-1）。使う側は借りて返し、画面が返したときに誰も使っていなければ、その場で閉じる。サーバーの文書だけは
 * 少し待ってから閉じる（すぐ開き直した画面が、文書を取り直さずに済む。{@link ClientWebManager#closeUnused}）。
 */
public final class SessionUse {
    /** 誰も使っていないサーバーの文書を閉じるまで（ミリ秒）。届いた文書を画面や面が使い始めるまでの間も、この時間だけ待つ。 */
    public static final double GRACE_MS = 10_000;
    /** 世界の面を最後に描いてから、見えなくなったとみなすまで（ミリ秒）。少し目を離しただけの面は閉じない。 */
    public static final double SURFACE_IDLE_MS = 120_000;

    private final Set<SessionUser> users = ConcurrentHashMap.newKeySet();
    /** 世界の面を最後に描いた時刻（まだなら NaN）。 */
    private volatile double drawnAt = Double.NaN;
    /** 使う側がいないのを初めて見た時刻（いれば NaN）。 */
    private double unusedSince = Double.NaN;

    public void take(SessionUser user) { users.add(user); }

    public void giveBack(SessionUser user) { users.remove(user); }

    public boolean unused() { return users.isEmpty(); }

    /** 世界の面として描いた（描画のスレッド。描くたびに呼ぶ）。 */
    public void drawn(double now) { drawnAt = now; }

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
