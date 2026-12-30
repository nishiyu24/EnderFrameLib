/**
 * The public API of EnderFrameLib.
 *
 * <h2>Stability</h2>
 * Types in this package and its subpackages are the supported surface and carry
 * {@link org.jetbrains.annotations.ApiStatus.AvailableSince}. Everything else in
 * {@code com.nishiyu.enderframelib} is implementation: its packages are marked
 * {@link org.jetbrains.annotations.ApiStatus.Internal} and may change or
 * disappear in any release. The same holds for the few members and types in here
 * that carry that mark; they connect the API to the implementation.
 *
 * <h2>Entry points</h2>
 * <ul>
 *   <li>{@link com.nishiyu.enderframelib.api.EnderFrameAPI} — open screens and HUDs,
 *       publish pub/sub data, register providers.</li>
 *   <li>{@link com.nishiyu.enderframelib.api.state.UIState} — one UI on the server: its values,
 *       its page, its viewers and its actions.</li>
 *   <li>{@link com.nishiyu.enderframelib.api.WebActionReceiver} — receive
 *       {@code onclick="server:…"} actions on a menu or block entity.</li>
 *   <li>{@link com.nishiyu.enderframelib.api.WebScreenBlockEntity} — expose a
 *       multiblock in-world screen.</li>
 * </ul>
 * KubeJS scripts do not use this package: they get the same operations as the global {@code EnderFrame} and the events
 * {@code EnderFrameEvents} (docs/kubejs.html).
 *
 * <h2>Client side</h2>
 * {@code com.nishiyu.enderframelib.api.client} must not be loaded on a dedicated server.
 * <ul>
 *   <li>{@link com.nishiyu.enderframelib.api.EnderFrameClientAPI} — open pages without a server; add template
 *       variables, templates and page extensions.</li>
 *   <li>{@link com.nishiyu.enderframelib.api.client.AbstractEnderScreen} and
 *       {@link com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen} — base classes for your own screens.</li>
 *   <li>{@link com.nishiyu.enderframelib.api.client.Surfaces} — pages on blocks, items, maps and as holograms,
 *       and from your own renderers.</li>
 *   <li>{@link com.nishiyu.enderframelib.api.client.ConfigScreens} — the settings screen of a mod that uses
 *       {@link com.nishiyu.enderframelib.api.config.EnderConfigManager}.</li>
 * </ul>
 *
 * <h2>Comment language</h2>
 * Javadoc in this package is written in English so that it is usable from outside
 * the project; comments inside the implementation packages are Japanese. See
 * {@code CONTRIBUTING.md}.
 */
package com.nishiyu.enderframelib.api;
