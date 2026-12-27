package com.nishiyu.enderframelib.network;


/** NBT を {@link WireTags} で書いたときの量（{@link WireTags#measure}）。{@link WireLimit} と比べる。 */
public record WireSize(long bytes, long tags, int depth) {

    public WireSize plus(WireSize other) {
        return new WireSize(bytes + other.bytes, tags + other.tags, Math.max(depth, other.depth));
    }

    public boolean fits(WireLimit limit) {
        return bytes <= limit.bytes() && tags <= limit.tags() && depth <= limit.depth();
    }

    /** ログに出す「大きさ / 上限」。 */
    public String describe(WireLimit limit) {
        return bytes + " / " + limit.bytes() + " bytes, " + tags + " / " + limit.tags() + " tags, depth " + depth + " / " + limit.depth();
    }
}
