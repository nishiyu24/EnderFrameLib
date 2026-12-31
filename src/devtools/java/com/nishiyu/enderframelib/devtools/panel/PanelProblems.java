package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageCheck;
import com.nishiyu.enderframelib.resource.PageProblem;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** パネルに出す、ページの間違い。Minecraft のスレッド。 */
public interface PanelProblems {
    /** 今の間違いの全て。 */
    List<PageProblem> of(OpenPage page);

    /** 最後に見て回ったときの数（何も調べない。パネルを閉じている間も、毎フレーム聞く）。 */
    int known(SessionContext page);

    /** ページのファイルを調べた答え（まだなら null）。 */
    @Nullable PageCheck check(OpenPage page);
}
