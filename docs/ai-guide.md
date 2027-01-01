# Making pages with EnderFrameLib: a guide for AI tools

EnderFrameLib draws HTML and CSS inside Minecraft (NeoForge): screens, machines with item slots, overlays (HUDs), and screens on blocks,
items and in the air. The pages are drawn by a UI engine in Java, not by a browser. This file holds what you need to write such a page and
the Java that feeds it. It is written for AI tools, and people can read it too. With EnderFrameLib DevTools, the tool `guide` returns it, whole
or one part.

Parts: [Rules](#rules), [Files](#files), [Ways to show a page](#ways-to-show-a-page), [Values](#values), [Actions](#actions),
[Minecraft elements](#minecraft-elements), [HTML](#html), [CSS](#css), [Java](#java), [Examples](#examples), [Checking](#checking),
[Mistakes to look for](#mistakes-to-look-for).

## Rules

1. Write plain HTML and CSS as for a modern browser, without a framework, a bundler or a CDN. What is different is listed below. Do not guess
   attributes: only those in this file exist.
2. The server decides. A page only shows values and sends actions. Everything that a page sends can be forged, so check each value in Java
   again: does the offer exist, can the player pay, is the text short enough.
3. Do not build HTML from changing data. Write the page once, put `{{key}}` in it, and change values. Text from players goes into a value,
   never into the HTML.
4. Do not use `<script>`. Scripts of pages that a server sends never run. Use values, actions, CSS, and Java.
5. In Java, use only `com.nishiyu.enderframelib.api` and the packages below it. All other packages are internal. Types in `api.client` exist
   only on the client: never touch them in code that a server loads.
6. Look at the page before you say that it is done. See [Checking](#checking).

## Files

| File in `src/main/resources/` | Name | Who reads it | In Java |
| --- | --- | --- | --- |
| `assets/mymod/enderframe_ui/shop.html` | `mymod:shop` | the client, from the mod or a resource pack | `Ui.template("mymod:shop")` |
| `data/mymod/enderframe_ui/shop.html` | `mymod:shop` | the server, from the mod or a datapack, and sends it | `Ui.datapack("mymod:shop")` |

- Names use lower case letters, digits, `_`, `-`, `.` and `/` for folders.
- A page needs no `<html>`, `<head>` or `<body>` tags. A `<style>` at the top is enough.
- Other files are found from the folder of the page: `style.css`, `img/coin.png`. From another place, write the name: `mymod:img/coin.png`
  is `enderframe_ui/img/coin.png` of the mod `mymod`.
- `item:minecraft:diamond` in the `src` of an `<img>` is a picture of an item, also with a count: `item:minecraft:diamond*3`.
- Files next to a datapack page: the server sends CSS and pictures (`.png`, `.jpg`, `.gif`, `.svg`, up to 2 MB). It does not send video and sound.
- The HTML of a page that the server sends is at most 2,000,000 bytes.
- A theme gives a page its look: `<link rel="stylesheet" href="enderframelib:dark.css">`. In place of `dark` you can write
  `light`, `vanilla` (like the screen of a chest), `stone` (like the menus of Minecraft), `oak`, `copper`, `nether`, `ender`, `brass`, `slate`, `forest`, `paper`, `blueprint`,
  `terminal`, `sakura` or `contrast`.
  With `href="enderframelib:{{theme}}.css"` the value `theme` changes it while the page is open.
- All themes style plain elements, and have the classes `mc-panel`, `mc-card`, `mc-title`, `mc-btn` (with `mc-btn-primary` or `mc-btn-danger`), `mc-input`, `mc-window`,
  `mc-menu`, `mc-tooltip`, `mc-slot` and `mc-bar`, and the variables `--bg-base`, `--bg-surface`, `--bg-elevated`, `--bg-slot`, `--border`, `--text-main`, `--text-sub`, `--accent`,
  `--on-accent`, `--success`, `--danger`, `--warning` and `--radius`. Use these colours instead of your own. In `vanilla` and `stone` the page is see-through: put all text into a `mc-panel`.
- In a theme `--pixel` is one pixel of the GUI of Minecraft: `2px`, or `1px` on a page up to 400px wide (the screen of a container). Write your own sizes with it: `calc(18 * var(--pixel))`.

## Ways to show a page

| You want | Use | Unit and size |
| --- | --- | --- |
| A screen that the server opens | `open(player, ui)` | CSS pixels. `size(320, 200)`, or the whole window without it |
| A screen with item slots | `open(player, ui, PageMenu.create()…)` | one CSS pixel is one GUI unit; 176 by 166 without a size |
| An overlay | `hud(player, ui)` | the window is always 720 CSS pixels high, so 1280 by 720 at 16:9 |
| A notice, also in front of the open screen | `hud(player, ui, HudOptions.notice(4))` | the same; gone after 4 seconds. `HudOptions.front()` stays. It never takes the mouse |
| A screen on blocks | a block entity that extends `EnderScreenBlockEntity` | 64 CSS pixels for each block |
| A page in the air or on an item | `showSurface` on the server, `Surfaces` on the client | the size that you give |
| A screen that needs no server | a class that extends `AbstractEnderScreen` | the size that you give, or the window |

Which kind of `Ui`: `Ui.template` for a page of a mod, `Ui.datapack` when a server owner should be able to change it or when the client must not
know it before, `Ui.html` only for a page of a few lines. `Ui.template` needs to know what it belongs to: `.at(blockEntity)` or `.instance("mymod:board")`.
`Ui.datapack` and `Ui.html` belong to one player, unless you give an id with `.session("mymod:board")`. A page with an id goes only to the players you show it to
(`open`, `hud`, `addViewer`, or `addSurfaceViewer` without a screen), and to those near a block screen that shows it. Knowing the id is not enough. Call `setPublic(true)` on
its `UIState` only when clients find the page by its id alone, such as on an item that changes hands: then everyone who knows the id can see and use it.

A page keeps its size. Add `.allowZoom()` to the `Ui` (`allowZoom()` in the constructor of a screen class, `zoom: true` in KubeJS) only when it reads well at other sizes,
such as a map or a long text: the player can then zoom it with Ctrl and the wheel (Ctrl+0 goes back), from 50% to 300%. A page that fills the window gets fewer or more CSS pixels, so
let it wrap and scroll. A page of a fixed size only gets smaller. Use `onwheel` or `preventDefault()` only where the page needs the wheel for itself.

A page without a background is transparent. On a screen, set one on `body` or use a theme. On a HUD, leave it out.

## Values

The server sets values (`page.set("money", 12)`), and the page shows them. A value that did not change is not sent.

| In the page | What it does |
| --- | --- |
| `{{money}}` | The value, in text and in attributes |
| `{{offer.name}}` | A field of a row, inside `data-for="offer in offers"` |
| `{{i18n:mymod.shop.money, money}}` | A text of the language file `assets/mymod/lang/en_us.json`, with values for its `%s` |
| `{{@player_name}}` | Something that the client knows. The list is below |
| `data-bind="money"` | The text of the element |
| `data-bind="value:progress"` | An attribute. Several with commas: `value:progress, title:name` |
| `data-bind="style.width:percent"` | One CSS property |
| `data-if="error"` | The element is there only when the condition is true |
| `data-show="count > 0"` | The same with `display: none` |
| `data-class="open:running, low:energy < 10"` | Classes, each with a condition |
| `data-for="offer in offers"` | Repeats what is inside for each row of a list |
| `data-model="name"` | On a field: joins it with a value, in both directions |
| `data-i18n="key"`, `data-i18n-placeholder="key"`, `data-i18n-title="key"` | Translated text, placeholder and title |
| `data-channel="mymod:stats"` | Values inside come from a channel that the server feeds with `publish` |

- A condition is one of `key`, `!key`, and `key == value` with `==`, `!=`, `<`, `<=`, `>` or `>=`. The right side is a number or a word as it is,
  not another key. There is no `&&`, no `||`, no arithmetic and no function call. Work it out in Java, and set another value.
- When a value is itself a translation key, such as `item.minecraft.bread`, write `{{name | i18n}}`.
- Give each row of a list a field `id` that is different in each row. When the list changes, the page then keeps the elements of a row, with typed text and focus.
  Without it, rows are matched by their place. An `id` attribute inside a row gets an ending of its own: use classes in the CSS.
- Empty text, `0` and `false` are false in a condition. In a text, `true` is shown as `1` and `false` as `0`.
- A `{{key}}` that nobody has set stays on the page as it is written. Set all values right after `open`.
- `{{@…}}`: `air`, `armor`, `biome`, `dimension`, `food`, `fps`, `held_item`, `held_item_count`, `held_item_name`, `hp`, `hp_percent`, `lang`, `max_hp`,
  `player_name`, `player_uuid`, `time`, `x`, `y`, `z`, `xp_level`.
- An `ItemStack` as a value becomes the text that `item:` reads, with its count and its enchantments: `<img src="item:{{offer.icon}}">`.
  An `Ingredient` becomes the text of everything that it accepts.
- A recipe for a page: `RecipeText recipe = RecipeText.of(player.level(), id)`, `null` when there is none. Then `page.set("grid", recipe.grid())` for
  `data-for="cell in grid"` with `item:{{cell.item}}`, and `recipe.width()`, `recipe.result()`, `recipe.station()`, `recipe.time()` (in ticks).

## Actions

| In the page | What it does |
| --- | --- |
| `onclick="server:buy"` | Sends the action `buy` to the server |
| `onclick="server:buy:sword"` | The same with a value. In a list: `server:buy:{{offer.id}}` |
| `onclick="save"` | Without `server:`, calls `onAction("save", …)` of your own screen class on the client |
| `onchange="server:name"` | On a field: sends its value when the player leaves it, or presses Enter in it. `oninput` sends it with every letter |
| `data-forward="keydown:key" data-forward-action="pressed"` | Any event, and what is sent with it: `value`, `key`, `point`, `target` or `none` |
| `data-sound="none"` | No click sound. Or the name of a sound |

- In Java: `page.onAction("buy", (player, data) -> { String id = data.getString("Value"); … })`. The value is always text. A checkbox sends `true` or `false`.
- `onclick`, `onchange` and the others hold the name of an action, not JavaScript.
- Windows that the player moves, menus with a right click, tooltips of HTML and a colour picker: write the elements, and name them with CSS selectors in Java,
  on a `UIState` or in `registerWebActions()`: `addControl(PageControl.window("#bag", ".mc-title"))`, `PageControl.menu(".row", ".mc-menu")`,
  `PageControl.tooltip("#tint", "#tint-tip")`, `PageControl.colorPicker("#tint")` for an `<input type="color">`. Write `popover` on the menu and `popover="manual"` on the tooltip.
  In KubeJS: `page.window("#bag", ".mc-title")`, `page.menu(…)`, `page.tooltip(…)` and `page.colorPicker("#tint")`. Do not write the keys, the places or `role` yourself.
- What only changes the look needs no action: use `<details>`, `<dialog>`, `popover`, `:checked` and `:hover`.

## Minecraft elements

Always write an end tag: `<mc-slot index="0"></mc-slot>`.

| Element | What it shows |
| --- | --- |
| `<mc-slot index="0"></mc-slot>` | A slot of the `PageMenu`, numbered from 0 in the order that you added them. 18 by 18 |
| `<mc-slot-grid start="0" cols="9" rows="3"></mc-slot-grid>` | Several slots |
| `<mc-inventory start="2"></mc-inventory>` | The inventory of the player and the hotbar, 162 wide. `start` is the number of slots before it |
| `<mc-bar value="{{heat}}" max="100" color="#f38ba8"></mc-bar>` | A bar. Also `<mc-energy value="…" max="…"></mc-energy>` and `<mc-tank fluid="lava" value="…" max="…"></mc-tank>` |
| `<img src="item:minecraft:diamond*3" width="32" height="32">` | An item, blocks in 3D |
| `<img src="item:#minecraft:planks" width="32" height="32">` | One item of the tag after the other. Also a few items: `item:minecraft:coal\|minecraft:charcoal` |
| `<mc-fluid fluid="minecraft:water"></mc-fluid>` | A fluid |
| `<mc-entity entity="minecraft:zombie"></mc-entity>` | A creature that turns. 48 by 48. To hold it still or turn it, give it an `id` and call `setEntityPose(id, EntityPose.facing(30).asStill())` in Java, `page.entity(id, {yaw: 30, still: true})` in KubeJS |
| `<mc-scene data-blocks="0,0,0:minecraft:stone;0,1,0:minecraft:torch" auto-rotate="true"></mc-scene>` | Blocks that the player can turn |

- Any element with `data-slot="0"` is a slot too. `data-item="minecraft:diamond"` on an element tells recipe viewers (JEI, EMI, REI) which item it shows.
- `mc-slot`, `mc-bar` and the other bars become a `<div>` with that name as the class. In CSS, write `.mc-slot`, not `mc-slot`.
- Give slots in a flex row `flex: none`, or they are squeezed.

## HTML

The elements of text, lists, tables, forms, `<details>`, `<dialog>`, `<progress>`, `<meter>`, `<svg>`, `<canvas>`, `<video>` and `<audio>` work, and
so does the attribute `popover`. These do not:

- Not supported: `<iframe>`, `<object>`, `<embed>`, `<math>`, `<ruby>` and `<map>`. Of `<picture>`, only its `<img>` counts.
- Not as fields: `<input>` of the types `date`, `time`, `month`, `week`, `file` and `image`. Use a text field or a `<select>`.
  For a file of the player, call `chooseFile(FileChoice.of("json"), file -> …)` in your own screen class. A page of the server cannot ask for one.
- Fields need a `<label>`, and a button that is only a picture needs `aria-label`. The narrator of Minecraft reads them.
- A `<form>` sends nothing by itself. Use actions.

## CSS

Read as in a browser: flexbox, grid with `subgrid`, columns, `float`, `position` with `sticky`, `gap`, `aspect-ratio`, `calc()`, `min()`, `clamp()`, variables,
`@property`, nesting, `@layer`, `@media`, `@container`, `@supports`, `@scope`, `@starting-style`, `:has()`, `:is()`, `:nth-child()`, `::before`, `::after`, transitions,
`@keyframes`, 2D transforms, gradients, `filter`, `backdrop-filter`, `clip-path`, `mask-image`, `border-image`, `box-shadow`, `text-shadow`, `mix-blend-mode`,
`color-mix()`, `oklch()`, `light-dark()`, and `@font-face` with fonts of your mod.

All of these are read, for example:

```css
.panel {
  display: grid; grid-template-columns: repeat(auto-fill, minmax(64px, 1fr)); gap: 8px;
  padding: 12px; border: 1px solid #45475a; border-radius: 6px;
  background: linear-gradient(#313244, #1e1e2e); color: color-mix(in oklab, white 90%, blue);
  &:hover { border-color: #89b4fa; }
  & > .title { font: bold 14px sans-serif; text-overflow: ellipsis; overflow: hidden; white-space: nowrap; }
}
.icon { image-rendering: pixelated; width: 32px; aspect-ratio: 1; object-fit: contain; }
.card:has(input:checked) { transform: translateY(-2px) scale(1.02); transition: transform .15s ease-out; }
@media (max-width: 400px) { .panel { grid-template-columns: 1fr; } }
@keyframes pulse { 50% { opacity: .5; } }
```

A declaration that the engine does not know is dropped, as in a browser. Do not use these:

- Properties: `all`, `animation-composition`, `animation-timeline`, `backface-visibility`, `background-blend-mode`, `background-position-x`, `background-position-y`,
  `box-decoration-break`, `caret-color`, `color-scheme`, `corner-shape`, `field-sizing`, `fill`, `font-size-adjust`, `font-synthesis`, `font-variant-numeric`,
  `font-variation-settings`, `initial-letter`, `interpolate-size`, `line-clamp`, `mask-border`, `offset-path`, `overflow-clip-margin`, `overscroll-behavior`,
  `perspective-origin`, `resize`, `scroll-margin`, `scroll-padding`, `scroll-snap-type`, `scrollbar-color`, `scrollbar-gutter`, `shape-outside`, `stroke`,
  `text-decoration-color`, `text-decoration-style`, `text-decoration-thickness`, `text-emphasis`, `text-underline-offset`, `touch-action`, `transform-style`,
  `transition-behavior`, `view-transition-name`, `zoom`.
- Selectors: `:autofill`, `:default`, `:user-invalid`, `:user-valid`.
- Rules: `@font-palette-values`, `@function`, `@position-try`, `@view-transition`.

Instead of `line-clamp`, write `-webkit-line-clamp`. Instead of the parts of `text-decoration`, write it as a whole: `text-decoration: underline wavy red`. The
`fill` and `stroke` of an SVG go into its attributes. In `transform`, `perspective()`, `translateZ()` and `scaleZ()` do nothing.

- Text is in a plain sans-serif font. `font-family: minecraft` is the font of Minecraft.
- 16px is easy to read on a screen. In a page with slots, one CSS pixel is one GUI unit: use 8px there, or 9px with the font of Minecraft.
- An animation costs time in every frame. Move things with `transform` and `opacity`, and stop them when nothing happens.

## Java

`EnderFrameAPI.get()` is the entrance on the server. All pages are listed in [the API at a glance](api.html).

- Before `open`, ask `EnderFrameAPI.get().isInstalledFor(player)`. For a player without EnderFrameLib, `open` and `hud` return a state as for everybody else, but nobody sees the page.
- `open` returns the `UIState` of the page, or `null` when a mod refused the player. With a `PageMenu` it also returns `null` for a player without EnderFrameLib. Handle `null`.
- `state.set(key, value)` takes text, numbers, booleans, `ItemStack`, lists and maps. For `data-for`, set a list of maps.
- Call it on the server thread. From a tick, call `set` as often as you like: only changes are sent, at the end of the tick.
- For a machine, use `PageMenu`. Do not write a menu type, a menu class or a screen. Only when Java on the client must handle keys, draw or move slots, or when the mod has a menu class
  already, extend `AbstractEnderContainerScreen`.
- For a screen on blocks, override `onScreenState(state)` in the block entity: set the values that are missing, and register every `onAction`. Do not do it in `onScreenFormed`: after a
  restart it does not run for a template, and the buttons would do nothing.
- A channel (`publish`) replaces all its values each time. At most 256 values in a channel, 256 channels on a server, and 64 for one player at a time.
- `addSubscriptionCheck` is asked about the channels of all mods: `(player, channel) -> !channel.startsWith("mymod:") || player.hasPermissions(2)`.
- `EnderConfigManager` is for what a player chooses for their own game, such as colours. Rules of the game go into `ModConfigSpec` of NeoForge with `ModConfig.Type.SERVER`.
- `Ui.template(…).at(blockEntity)` shares one state between all players who look at the block, and closes it with the block.
- For the client, extend `AbstractEnderScreen`, register actions and values in `registerWebActions()`, and open it with `Minecraft.getInstance().setScreen(…)`.
- Read a field with `readInputValue(id, text -> …)`, not from an old event.

## Examples

### A shop: values, a list, an action with a value

```html
<!-- data/mymod/enderframe_ui/shop.html -->
<link rel="stylesheet" href="enderframelib:dark.css">
<style>
  body { padding: 12px; }
  .offer { display: flex; align-items: center; gap: 8px; padding: 4px 0; }
  .offer span { flex: 1; }
</style>
<h2>Shop</h2>
<p>You have {{money}} emeralds.</p>
<div data-for="offer in offers">
  <div class="offer">
    <img src="item:{{offer.icon}}" width="24" height="24">
    <span>{{offer.name | i18n}}</span>
    <button class="mc-btn" onclick="server:buy:{{offer.id}}">Buy for {{offer.price}}</button>
  </div>
</div>
```

```java
package com.example.mymod;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class Shop {
    private record Offer(String id, Item item, int count, int price) {}

    private static final List<Offer> OFFERS = List.of(
            new Offer("bread", Items.BREAD, 4, 1),
            new Offer("sword", Items.IRON_SWORD, 1, 5));

    private Shop() {}

    public static void open(ServerPlayer player) {
        if (!EnderFrameAPI.get().isInstalledFor(player)) { // such a player would see nothing
            player.sendSystemMessage(Component.literal("The shop needs the mod EnderFrameLib."));
            return;
        }
        UIState page = EnderFrameAPI.get().open(player, Ui.datapack("mymod:shop").size(320, 200));
        if (page == null) return; // a mod refused the player

        page.set("money", money(player));
        page.set("offers", OFFERS.stream().map(offer -> Map.of(
                "id", offer.id,
                "icon", new ItemStack(offer.item, offer.count),
                "name", offer.item.getDescriptionId(),
                "price", offer.price)).toList());
        page.onAction("buy", (buyer, data) -> {
            buy(buyer, data.getString("Value"));
            page.set("money", money(buyer));
        });
    }

    private static int money(ServerPlayer player) {
        return player.getInventory().countItem(Items.EMERALD);
    }

    private static void buy(ServerPlayer player, String id) {
        for (Offer offer : OFFERS) {
            if (!offer.id.equals(id) || money(player) < offer.price) continue; // never trust the client
            player.getInventory().clearOrCountMatchingItems(stack -> stack.is(Items.EMERALD), offer.price, player.inventoryMenu.getCraftSlots());
            player.getInventory().placeItemBackInInventory(new ItemStack(offer.item, offer.count));
        }
    }
}
```

### A machine with item slots

```html
<!-- assets/mymod/enderframe_ui/crusher.html -->
<style>
  body { margin: 0; padding: 7px; background: #c6c6c6; color: #404040; font: 8px sans-serif; }
  .work { display: flex; align-items: center; justify-content: center; gap: 10px; height: 34px; }
  .work > * { flex: none; }
  progress { width: 48px; height: 6px; }
</style>
<div>Crusher</div>
<div class="work">
  <mc-slot index="0"></mc-slot>
  <progress max="100" value="{{progress}}"></progress>
  <mc-slot index="1"></mc-slot>
</div>
<mc-inventory start="2"></mc-inventory>
```

```java
package com.example.mymod;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.api.SlotRule;
import com.nishiyu.enderframelib.api.Ui;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Turns cobblestone into gravel. */
public class Crusher extends BlockEntity {
    private static final int TIME = 100; // ticks for one item

    private final SimpleContainer items = new SimpleContainer(2); // 0: in, 1: out
    private int progress;

    public Crusher(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        items.addListener(changed -> setChanged());
    }

    /** Call it on the server, from useWithoutItem of your block. */
    public void open(ServerPlayer player) {
        EnderFrameAPI.get().open(player, Ui.template("mymod:crusher").at(this), PageMenu.create()
                .slot(items, 0, slot -> slot.accepts(Ingredient.of(Items.COBBLESTONE)))
                .slot(items, 1, SlotRule::takeOnly)
                .value("progress", () -> progress * 100 / TIME)
                .size(176, 136)
                .at(this));
    }

    /** Call it on the server, from the ticker of your block. */
    public void tick() {
        ItemStack out = items.getItem(1);
        boolean room = out.isEmpty() || out.is(Items.GRAVEL) && out.getCount() < out.getMaxStackSize();
        if (items.getItem(0).isEmpty() || !room) {
            progress = 0;
            return;
        }
        if (++progress < TIME) return;
        progress = 0;
        items.removeItem(0, 1);
        items.setItem(1, new ItemStack(Items.GRAVEL, out.getCount() + 1));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items.getItems(), registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ContainerHelper.loadAllItems(tag, items.getItems(), registries);
    }
}
```

### An overlay

```html
<!-- data/mymod/enderframe_ui/money.html -->
<style>
  body { margin: 0; }
  #money {
    position: fixed; top: 12px; right: 12px;
    display: flex; align-items: center; gap: 6px; padding: 6px 12px;
    border-radius: 8px; background: rgb(0 0 0 / 50%); color: white; font: 20px sans-serif;
  }
</style>
<div id="money"><img src="item:minecraft:emerald" width="24" height="24"><span>{{money}}</span></div>
```

```java
package com.example.mymod;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = "mymod")
public final class MoneyHud {
    private MoneyHud() {}

    /** One overlay for each player. The id keeps it apart from the overlays of other mods. */
    private static String id(ServerPlayer player) {
        return "mymod:money/" + player.getStringUUID();
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) EnderFrameAPI.get().hud(player, Ui.datapack("mymod:money").session(id(player)));
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 10 != 0) return;
        UIState hud = EnderFrameAPI.get().findState(id(player));
        if (hud != null) hud.set("money", player.getInventory().countItem(Items.EMERALD)); // sent only when it changed
    }
}
```

More are in the [recipes](recipes.html): a screen on blocks, a form with checks, a client screen with a key, settings, tabs, a question before an action.

## Checking

With EnderFrameLib DevTools and `/ef dev ai on` in the game, you have tools for this:

1. `open` the page with the values that the Java code sets, and in its real size. The answer has a picture, the values that you forgot, and the mistakes with
   file and line.
2. Look at the picture. Is everything inside, readable, and lined up?
3. Try the cases that break a layout: no rows, 50 rows, a long name, a large number, and a small window. Use `change` for that.
4. `click` and `type` what a player would. The answer names the action and the value that the page sent.
5. Edit the file, and call `picture`. The file is read again, and the answer says what changed.
6. `inspect` tells why an element looks as it does, with the rules, their files and their lines.

Without the tools: `/ef dev problems` lists the mistakes of the open pages, and F12 opens a panel with the elements. `./gradlew runPageTests` compares pages with
saved pictures ([how to set it up](commands-and-devkit.html#section-3)).

## Mistakes to look for

- `{{key}}` is on the page: nobody has set the value, or its name is misspelled.
- A condition is always false: it has `&&`, or compares two keys.
- Typed text jumps to another row: the rows have no field `id`, or two rows have the same one.
- A button does nothing: `onclick` has JavaScript, or `server:` is missing, or the name in `onAction` is different.
- A button on a block stops working after a restart: `onAction` is not in `onScreenState`.
- Nobody sees the page, and there is no error: the player does not have EnderFrameLib.
- The world shines through: the page has no background.
- The page is cut off: it is larger than the size in `size(…)`. Give a long list its own `overflow-y: auto` and a height.
- A slot is empty or shows the wrong item: the numbers in the page and the order in `PageMenu` differ.
- It works in single player and crashes a server: a type of `api.client` or `net.minecraft.client` is used in common code.
- The text is wrong in another language: texts are in the HTML and not in the language files.
