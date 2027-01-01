package com.nishiyu.enderframelib.api.state;

import org.jetbrains.annotations.ApiStatus;

/**
 * Something that elements of a page can do for the player: be moved like a window, open a menu with the right mouse button, show a
 * tooltip, pick a colour. The elements are plain HTML and CSS; a control only adds the movement, the keys and what the narrator says.
 * Add it with {@code addControl} of a {@code UIState} (from the server), an {@code EnderScreen} or a {@code ClientSession}.
 *
 * <pre>{@code
 * state.addControl(PageControl.window("#bag", ".title"));       // moved by its title
 * state.addControl(PageControl.menu(".row", ".row-menu"));      // right click, or the menu key
 * state.addControl(PageControl.tooltip("#heart", "#heart-tip"));
 * state.addControl(PageControl.colorPicker("input[type=color]"));
 * }</pre>
 *
 * <p>The elements are named with CSS selectors, so a control also works for elements that are added later, such as the rows of a
 * {@code data-for}. Everything works with the keyboard alone, and nothing goes past the edge of the page.</p>
 *
 * @param kind     what the elements can do
 * @param elements the CSS selector of the elements
 * @param part     the CSS selector of the element that belongs to each of them: the handle, the menu or the tooltip. Empty for a colour picker
 */
@ApiStatus.AvailableSince("2.0")
public record PageControl(Kind kind, String elements, String part) {
    /** What an element with a control can do. */
    @ApiStatus.AvailableSince("2.0")
    public enum Kind { WINDOW, MENU, TOOLTIP, COLOR_PICKER }

    /** The longest selector. */
    private static final int MOST = 200;

    /** @throws IllegalArgumentException when a selector is missing or longer than 200 characters */
    public PageControl {
        elements = selector(elements, "the elements");
        part = kind == Kind.COLOR_PICKER ? "" : selector(part, "the " + (kind == Kind.WINDOW ? "handle" : kind == Kind.MENU ? "menu" : "tooltip"));
    }

    private static String selector(String selector, String what) {
        if (selector == null || selector.isBlank()) throw new IllegalArgumentException(what + " need a CSS selector, such as \"#bag\"");
        if (selector.length() > MOST) throw new IllegalArgumentException("a selector has at most " + MOST + " characters, not " + selector.length());
        return selector.strip();
    }

    /**
     * The player moves each of {@code windows} by its {@code handle}: with the mouse, or with the arrow keys when the handle has the
     * focus. The window that was used last is in front.
     *
     * @param handle an element inside of the window, such as its title. Buttons in it still work
     */
    public static PageControl window(String windows, String handle) { return new PageControl(Kind.WINDOW, windows, handle); }

    /**
     * A right click on one of {@code elements} opens its menu there; with the keyboard it is the menu key or Shift+F10. The entries are the
     * buttons and links of the menu. Write {@code popover} on the menu, so that it is hidden until then.
     *
     * @param menu the menu inside of the element, or the nearest one around it: every row can have its own, or all rows share one
     */
    public static PageControl menu(String elements, String menu) { return new PageControl(Kind.MENU, elements, menu); }

    /**
     * {@code tooltip} is shown while the mouse rests on one of {@code elements}, or when it gets the focus with the keyboard. Write
     * {@code popover="manual"} on the tooltip, so that it is hidden until then. For plain text, the {@code title} attribute is enough.
     *
     * @param tooltip the tooltip inside of the element, or the nearest one around it
     */
    public static PageControl tooltip(String elements, String tooltip) { return new PageControl(Kind.TOOLTIP, elements, tooltip); }

    /**
     * {@code fields}, which are {@code <input type="color">}, open a colour picker. What is picked becomes the value of the field, as if
     * the player had typed it: {@code data-model}, {@code oninput} and {@code onchange} work.
     */
    public static PageControl colorPicker(String fields) { return new PageControl(Kind.COLOR_PICKER, fields, ""); }
}
