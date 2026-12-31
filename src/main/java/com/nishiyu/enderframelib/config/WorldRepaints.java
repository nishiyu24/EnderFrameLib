package com.nishiyu.enderframelib.config;

/** ワールドの画面を 1 秒に描き直す回数（プレイヤーの設定。EF5-2）。 */
public enum WorldRepaints {
    AUTO("Auto", 33), FPS_5("5", 200), FPS_15("15", 66), FPS_30("30", 33), FPS_60("60", 16), UNLIMITED("Unlimited", 0);

    private final String label;
    private final int ms;

    WorldRepaints(String label, int ms) {
        this.label = label;
        this.ms = ms;
    }

    /**
     * 動くページを描き直す最短の間隔（ms。0 なら毎フレーム）。{@code asked} は画面が決めた間隔（0 なら決めていない）。{@link #AUTO} は画面が
     * 決めたとおりにし、ほかは上限なので、画面が決めた間隔は延ばすだけ。
     */
    public int intervalMs(int asked) {
        return asked <= 0 ? ms : this == AUTO ? asked : Math.max(asked, ms);
    }

    /** 設定の画面と設定ファイルに出る名前。 */
    @Override public String toString() { return label; }
}
