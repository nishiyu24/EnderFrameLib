package com.nishiyu.enderframelib.client;

/** {@link WorkTimes} を聞く物。仕事をしたスレッドで呼ぶので、すぐ返す。 */
public interface WorkListener {
    /** ページを開くか、初めから読み直すように頼まれた。 */
    default void asked(long at) {}

    /** 文書を替えた。この後に初めて終わる {@link WorkPart#FRAME} が、新しいページを組んでいる。 */
    default void loaded(long at) {}

    /** 仕事か、サーバーを待つ時間が始まる。ここでした事の時間は、その仕事に入らない。 */
    default void starts(WorkPart part) {}

    /** @param what 何の仕事か（ファイルの名前など。無ければ空） */
    void ended(WorkPart part, String what, long from, long until);
}
