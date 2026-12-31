package com.nishiyu.enderframelib.devtools.page;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import java.util.ArrayList;
import java.util.List;

/** 要素 1 つだけに合う CSS のセレクター（EF13-9）。 */
final class Selectors {
    private Selectors() {}

    static String of(Element el) {
        List<String> steps = new ArrayList<>();
        for (Element at = el; at != null; at = at.getParentElement()) {
            String id = at.getId();
            if (!id.isEmpty() && at.getOwnerDocument().querySelectorAll(byId(id)).getLength() == 1) {
                steps.addFirst(byId(id));
                break;
            }
            steps.addFirst(step(at));
        }
        return String.join(" > ", steps);
    }

    private static String byId(String id) { return id.matches("-?[A-Za-z_][\\w-]*") ? "#" + id : "[id=\"" + id.replace("\\", "\\\\").replace("\"", "\\\"") + "\"]"; }

    /** 親の中での 1 つ（同じ種類の兄弟がいれば、何番目か）。 */
    private static String step(Element el) {
        String name = el.getLocalName();
        int nth = 1;
        for (Node up = el.getPreviousSibling(); up != null; up = up.getPreviousSibling()) if (up instanceof Element other && other.getLocalName().equals(name)) nth++;
        int all = nth;
        for (Node down = el.getNextSibling(); down != null; down = down.getNextSibling()) if (down instanceof Element other && other.getLocalName().equals(name)) all++;
        return all == 1 ? name : name + ":nth-of-type(" + nth + ")";
    }
}
