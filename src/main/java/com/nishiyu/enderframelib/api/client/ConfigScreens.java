package com.nishiyu.enderframelib.api.client;

import com.nishiyu.enderframelib.api.config.EnderConfig;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** The settings screen for a class with {@link EnderConfig} that was registered with {@link EnderConfigManager#register}. */
@ApiStatus.AvailableSince("2.0")
public final class ConfigScreens {

    private ConfigScreens() {}

    /** Opens the settings screen from the "Config" button of the mod in the mod list. Call it in the client constructor of the mod. */
    public static void register(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> create(parent, mod.getModId()));
    }

    /**
     * Creates the settings screen.
     *
     * @param parent the screen to go back to, or {@code null} for the game
     * @param modId  the id the config was registered with
     */
    public static Screen create(@Nullable Screen parent, String modId) {
        return ClientSupport.get().configScreen(parent, modId);
    }
}
