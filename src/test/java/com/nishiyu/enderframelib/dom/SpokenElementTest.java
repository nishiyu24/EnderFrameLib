package com.nishiyu.enderframelib.dom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.dom.SpokenElement.Role;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ページの要素から、読み上げる名前・値・状態を取り出す（EF5-6）。 */
class SpokenElementTest {

    /** {@code id=x} の要素を読む。 */
    private static SpokenElement read(String html) {
        try (View v = BulixEngine.html("<html><body>" + html + "</body></html>").size(400, 300).manualTime().build()) {
            v.frame(0, true);
            return SpokenElement.of(v.window().getDocument().getElementById("x"));
        }
    }

    private record Row(String html, Role role, String name, String value) {}

    private static final List<Row> ROWS = List.of(
            new Row("<button id=x>  Save \n all </button>", Role.BUTTON, "Save all", null),
            new Row("<button id=x title='Close the page'>×</button>", Role.BUTTON, "×", null),
            new Row("<button id=x aria-label='Close'>×</button>", Role.BUTTON, "Close", null),
            new Row("<b id=a>Sound</b><i id=b>volume</i><button id=x aria-label=no aria-labelledby='b a'>?</button>", Role.BUTTON, "volume Sound", null),
            new Row("<button id=x><img src='a.png' alt='Bin'><span aria-hidden=true>*</span></button>", Role.BUTTON, "Bin", null),
            new Row("<button id=x><img src='item:x:y' title='Diamond'></button>", Role.BUTTON, "Diamond", null),
            new Row("<button id=x>Go<span style='display:none'>hidden</span><script>1</script></button>", Role.BUTTON, "Go", null),
            new Row("<button id=x><div>One</div><div>Two</div></button>", Role.BUTTON, "One Two", null),
            new Row("<input id=x type=submit value=Send>", Role.BUTTON, "Send", null),
            new Row("<a id=x href='#'>Home</a>", Role.LINK, "Home", null),
            new Row("<label for=x>Name</label><input id=x value=Alex placeholder=who>", Role.EDIT, "Name", "Alex"),
            new Row("<label>Name <input id=x value=Alex></label>", Role.EDIT, "Name", "Alex"),
            new Row("<input id=x type=search placeholder='Search settings'>", Role.EDIT, "Search settings", ""),
            new Row("<textarea id=x title=Notes>one\ntwo</textarea>", Role.EDIT, "Notes", "one\ntwo"),
            new Row("<label for=x>Volume</label><input id=x type=range min=0 max=10 value=7>", Role.SLIDER, "Volume", "7"),
            new Row("<div id=x role=slider tabindex=0 aria-label=Speed aria-valuenow=3 aria-valuetext=fast></div>", Role.SLIDER, "Speed", "fast"),
            new Row("<label for=x>Size</label><select id=x><option value=s>Small<option value=l selected>Large</select>", Role.CHOICE, "Size", "Large"),
            new Row("<div id=x tabindex=0>Plain</div>", Role.OTHER, "Plain", null),
            new Row("<div id=x tabindex=0 onclick='go'>Tile</div>", Role.BUTTON, "Tile", null),
            new Row("<div id=x role=tab tabindex=0>Items</div>", Role.TAB, "Items", null),
            new Row("<button id=x></button>", Role.BUTTON, "", null));

    @Test
    @DisplayName("役割・名前・値")
    void roleNameAndValue() {
        for (Row row : ROWS) {
            SpokenElement e = read(row.html);
            assertEquals(row, new Row(row.html, e.role(), e.name(), e.value()));
        }
    }

    @Test
    @DisplayName("伏せ字の欄は、打った文字を読まない")
    void passwordsAreNotSpoken() {
        SpokenElement e = read("<label for=x>Password</label><input id=x type=password value=secret>");
        assertEquals("Password", e.name());
        assertNull(e.value());
        assertTrue(!e.toString().contains("secret"), e.toString());
    }

    @Test
    @DisplayName("印・押した状態・開け閉め")
    void states() {
        assertEquals(true, read("<input id=x type=checkbox checked>").on());
        assertEquals(false, read("<input id=x type=radio>").on());
        assertEquals(true, read("<div id=x role=switch aria-checked=true>a</div>").on());
        assertEquals(true, read("<button id=x aria-pressed=true>a</button>").on());
        assertNull(read("<button id=x>a</button>").on());
        assertEquals(true, read("<details open><summary id=x>More</summary>text</details>").expanded());
        assertEquals(false, read("<details><summary id=x>More</summary>text</details>").expanded());
        assertEquals(false, read("<button id=x aria-expanded=false>a</button>").expanded());
        assertNull(read("<button id=x>a</button>").expanded());
    }

    @Test
    @DisplayName("補足は aria-describedby か title から。名前と同じなら言わない")
    void description() {
        assertEquals("How loud", read("<p id=d>How loud</p><input id=x type=range aria-describedby=d title=other>").description());
        assertEquals("Close the page", read("<button id=x title='Close the page'>×</button>").description());
        assertEquals("", read("<button id=x title=Close></button>").description());
        assertEquals("", read("<button id=x title='Reset: 100' aria-label='Zoom Reset: 100'>↺</button>").description());
    }

    @Test
    @DisplayName("長い箱は途中までで止め、絵文字を半分に切らない")
    void longTextIsCut() {
        String name = read("<div id=x tabindex=0>" + "a".repeat(SpokenElement.NAME_LIMIT - 1) + "😀".repeat(400) + "</div>").name();
        assertEquals("a".repeat(SpokenElement.NAME_LIMIT - 1) + "…", name);
    }
}
