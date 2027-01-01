package com.nishiyu.enderframelib.api.client;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * A page for the tooltip of items. Register it with {@link Surfaces#tooltip}.
 *
 * <p>The tooltip is the first element in the {@code <body>} of the page. The size of its box is the size of the tooltip, in
 * GUI units (1 CSS pixel is 1 GUI unit). A shadow may reach outside of the box if the {@code <body>} has a padding for it.</p>
 *
 * <p>The page may use these values, and those of {@link #withValues}:</p>
 * <ul>
 *   <li>{@code {{item}}}: the item with its enchantments, damage and so on, as in {@code <img src="item:{{item}}">}
 *       ({@link com.nishiyu.enderframelib.api.ItemText})</li>
 *   <li>{@code {{id}}}: the id of the item, such as {@code minecraft:diamond_sword}</li>
 *   <li>{@code {{count}}}, {@code {{name}}}</li>
 *   <li>{@code {{color}}}: the color of the name, as in {@code #ffff55}</li>
 * </ul>
 *
 * <p>A page for the whole tooltip also gets the text that Minecraft and other mods would show: the first line is put into the
 * element with {@code id="name"}, and every other line becomes a {@code <div>} in the element with {@code id="lines"}. Colors,
 * bold and the like are kept. Pictures, such as the contents of a bundle, are not.</p>
 *
 * <pre>{@code
 * <body style="margin: 0; font: 8px sans-serif; color: #ddd">
 *   <div style="display: inline-block; padding: 4px; background: #102030; border: 1px solid {{color}}">
 *     <b id="name"></b>
 *     <progress max="100" value="{{percent}}"></progress>
 *     <div id="lines"></div>
 *   </div>
 * </body>
 * }</pre>
 *
 * <p>The page takes no input. While the page for another item is not ready yet, no tooltip is shown; if it is not ready after
 * half a second, Minecraft shows its own tooltip instead.</p>
 *
 * @param templateId the page: {@code "mymod:tool_tip"} is {@code assets/mymod/enderframe_ui/tool_tip.html}
 * @param whole      whether the page replaces the whole tooltip, with its frame, or is put into it below the name
 * @param maxWidth   the largest width, in GUI units. It is the width of the page for {@code vw} and for line breaks
 * @param maxHeight  the largest height, in GUI units
 * @param values     the values for the page, by key
 */
@ApiStatus.AvailableSince("2.0")
public record TooltipPage(String templateId, boolean whole, int maxWidth, int maxHeight, Function<ItemStack, Map<String, ?>> values) {
    /** The largest width and height when none are given. A window that is smaller than this is the limit. */
    public static final int DEFAULT_WIDTH = 240, DEFAULT_HEIGHT = 240;

    public TooltipPage {
        Objects.requireNonNull(templateId, "templateId");
        Objects.requireNonNull(values, "values");
        if (maxWidth <= 0 || maxHeight <= 0) throw new IllegalArgumentException("the size of a tooltip must be positive: " + maxWidth + "x" + maxHeight);
    }

    /** A page that replaces the whole tooltip, with its frame. */
    public static TooltipPage whole(String templateId) {
        return new TooltipPage(templateId, true, DEFAULT_WIDTH, DEFAULT_HEIGHT, stack -> Map.of());
    }

    /** A page inside of Minecraft's tooltip, below the name of the item. The frame and the lines stay as they are. */
    public static TooltipPage within(String templateId) {
        return new TooltipPage(templateId, false, DEFAULT_WIDTH, DEFAULT_HEIGHT, stack -> Map.of());
    }

    public TooltipPage withSize(int maxWidth, int maxHeight) {
        return new TooltipPage(templateId, whole, maxWidth, maxHeight, values);
    }

    /**
     * The values for the page. {@code values} is called on the Minecraft thread for every frame that shows the tooltip, so that the
     * page follows the item. It must be fast. A value is shown as its text; a {@link List} of {@code Map<String, String>} gives the
     * rows of a {@code data-for}. If it throws, the page is not shown for the item (the rest of the tooltip is), and the exception is
     * logged once.
     */
    public TooltipPage withValues(Function<ItemStack, Map<String, ?>> values) {
        return new TooltipPage(templateId, whole, maxWidth, maxHeight, values);
    }
}
