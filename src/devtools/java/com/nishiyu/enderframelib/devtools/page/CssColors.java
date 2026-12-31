package com.nishiyu.enderframelib.devtools.page;

import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** CSS の値の中の、色を書いた所（EF13-9）。色として読むのはエンジンで、ここは場所だけを探す。 */
public final class CssColors {
    /** 中の字を、色として読まない所。 */
    private static final Pattern OTHER = Pattern.compile("url\\([^)]*\\)|\"[^\"]*\"|'[^']*'", Pattern.CASE_INSENSITIVE);
    private static final Pattern COLOR = Pattern.compile("#(?:[0-9a-f]{8}|[0-9a-f]{6}|[0-9a-f]{3,4})(?![\\w-])|(?<![\\w-])(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch)\\([^()\"';{}]*\\)|(?<![\\w#.-])[a-z]+(?![\\w(-])",
            Pattern.CASE_INSENSITIVE);
    private static final Set<String> NAMES = Set.of(("transparent aliceblue antiquewhite aqua aquamarine azure beige bisque black blanchedalmond blue blueviolet brown burlywood cadetblue chartreuse chocolate coral "
            + "cornflowerblue cornsilk crimson cyan darkblue darkcyan darkgoldenrod darkgray darkgreen darkgrey darkkhaki darkmagenta darkolivegreen darkorange darkorchid darkred darksalmon darkseagreen "
            + "darkslateblue darkslategray darkslategrey darkturquoise darkviolet deeppink deepskyblue dimgray dimgrey dodgerblue firebrick floralwhite forestgreen fuchsia gainsboro ghostwhite gold goldenrod "
            + "gray green greenyellow grey honeydew hotpink indianred indigo ivory khaki lavender lavenderblush lawngreen lemonchiffon lightblue lightcoral lightcyan lightgoldenrodyellow lightgray lightgreen "
            + "lightgrey lightpink lightsalmon lightseagreen lightskyblue lightslategray lightslategrey lightsteelblue lightyellow lime limegreen linen magenta maroon mediumaquamarine mediumblue mediumorchid "
            + "mediumpurple mediumseagreen mediumslateblue mediumspringgreen mediumturquoise mediumvioletred midnightblue mintcream mistyrose moccasin navajowhite navy oldlace olive olivedrab orange orangered "
            + "orchid palegoldenrod palegreen paleturquoise palevioletred papayawhip peachpuff peru pink plum powderblue purple rebeccapurple red rosybrown royalblue saddlebrown salmon sandybrown seagreen "
            + "seashell sienna silver skyblue slateblue slategray slategrey snow springgreen steelblue tan teal thistle tomato turquoise violet wheat white whitesmoke yellow yellowgreen").split(" "));

    private CssColors() {}

    /** {@code value} の中の、{@code caret} のある所の色。そこに無ければ、初めの色。1 つも無ければ null。 */
    public static @Nullable ColorSpan find(String value, int caret) {
        Matcher found = COLOR.matcher(OTHER.matcher(value).replaceAll(other -> " ".repeat(other.group().length())));
        ColorSpan first = null;
        while (found.find()) {
            MatchResult at = found.toMatchResult();
            char start = at.group().charAt(0);
            if (start != '#' && !at.group().endsWith(")") && !NAMES.contains(at.group().toLowerCase(Locale.ROOT))) continue;
            ColorSpan span = new ColorSpan(at.start(), at.end());
            if (caret >= at.start() && caret <= at.end()) return span;
            if (first == null) first = span;
        }
        return first;
    }

    /** {@code value} の中の、初めの色の字（無ければ空）。 */
    public static String first(String value) {
        ColorSpan at = find(value, -1);
        return at == null ? "" : value.substring(at.from(), at.to());
    }
}
