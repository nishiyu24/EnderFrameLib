package com.nishiyu.enderframelib.api;

import org.jetbrains.annotations.ApiStatus;

/**
 * How long a registration made through {@link EnderFrameAPI} lasts.
 *
 * <p>Mod setup runs once per game launch, but a client can start and stop many integrated servers after
 * that (one per world). A check or provider registered from mod setup must therefore outlive the server.</p>
 */
@ApiStatus.AvailableSince("2.0")
public enum RegistrationScope {
    /** Lasts until it is removed explicitly or the game exits. Use this from mod setup. */
    GAME,
    /** Dropped when the current server stops. Use this from code that runs again for every server, such as scripts. */
    SERVER
}
