package com.nishiyu.enderframelib.api.config;


import org.jetbrains.annotations.ApiStatus;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a configuration class (a POJO or a class with static fields) to automatically bind
 * it to an HTML5/CSS3 configuration screen and JSON persistence.
 *
 * <h2>Languages</h2>
 * The screen takes its texts from the language files of the mod ({@code assets/<modid>/lang/*.json}). A text that is not there
 * is taken from the annotations.
 * <ul>
 *   <li>{@code <modid>.configuration.title}: the title of the screen</li>
 *   <li>{@code <modid>.configuration.category.<category>}: a category, in lower case with {@code _} between the words</li>
 *   <li>{@code <modid>.configuration.<field>} and {@code <modid>.configuration.<field>.tooltip}: the label and the description</li>
 *   <li>{@code <modid>.configuration.<field>.<value>}: a value of an enum or of {@link ConfigEntry#options}, as it is written in the file</li>
 * </ul>
 * {@code <modid>} is the id given to {@link EnderConfigManager#register}. The configuration file is the same in every language.
 */
@ApiStatus.AvailableSince("1.0")
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface EnderConfig {

    /**
     * Configuration file name (defaults to {@code <modId>.json} if omitted).
     */
    String fileName() default "";

    /**
     * Configuration screen title.
     */
    String title() default "";

    /**
     * Theme stylesheet to apply (e.g. {@code "enderframelib:dark.css"}, {@code "enderframelib:vanilla.css"},
     * {@code "enderframelib:brass.css"}, or any custom ResourceLocation).
     */
    String theme() default "enderframelib:dark.css";

    /**
     * Resource path to a custom HTML template for completely custom layouts (ResourceLocation string).
     */
    String customTemplate() default "";
}
