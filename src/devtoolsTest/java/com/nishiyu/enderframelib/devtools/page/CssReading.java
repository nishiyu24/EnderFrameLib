package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.resource.PageProblem;
import io.github.bulixengine.web.Window;
import java.util.List;

/** エンジンが、この名前の CSS を読むか（手引きの試験のため。{@link DroppedCss} と同じ見方）。ページの論理のスレッドで使う。 */
public final class CssReading {
    private final DroppedCss css;

    public CssReading(Window window) { css = new DroppedCss(window.newCSSStyleSheet()); }

    /** 読まれずに捨てられた物。 */
    public List<String> dropped(String sheet) { return css.inSheet(sheet, null).stream().map(PageProblem::subject).toList(); }

    /** どのプロパティでも書ける値で確かめる。 */
    public boolean property(String name) { return dropped("a{" + name + ":initial}").isEmpty(); }

    public boolean selector(String name) { return dropped((name.startsWith("::") || !name.endsWith("()") ? name : name.replace("()", name.contains("nth") ? "(2)" : "(b)")) + "{top:0}").isEmpty(); }

    /** 名前の後ろに要る物が違うので、どれか 1 つの形で読まれればよい。 */
    public boolean rule(String name) {
        return List.of("{a{top:0}}", " x;", " (min-width:1px){a{top:0}}", " (.a){a{top:0}}", " --x{syntax:'*';inherits:false}", " x{from{top:0}}", "{font-family:x;src:url(x)}", "{navigation:auto}", " --x{font-family:x}", " --x(){result:1px}")
                .stream().anyMatch(rest -> dropped(name + rest).isEmpty());
    }
}
