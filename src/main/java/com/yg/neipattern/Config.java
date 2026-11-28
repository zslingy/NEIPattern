package com.yg.neipattern;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

public class Config {

    private static final String CATEGORY_GENERAL = "general";
    private static final String CATEGORY_BUTTONS = "buttons";

    /** Draw the terminal buttons even when neoecoae is installed (A/B comparison only). */
    public static boolean forceEnableButtons = false;

    /** Horizontal placement of the upload buttons; 51 aligns with the terminal's right-side buttons. */
    public static int patternUploadButtonOffsetX = 51;

    /** Vertical offset of the upload buttons from the pattern terminal encode button. */
    public static int patternUploadButtonOffsetY = 9;

    public static void synchronizeConfiguration(File configFile) {
        Configuration configuration = new Configuration(configFile);

        forceEnableButtons = configuration.getBoolean(
            "forceEnableButtons",
            CATEGORY_GENERAL,
            forceEnableButtons,
            "Draw the pattern terminal upload buttons even when neoecoae is installed. "
                + "Two upload implementations on one terminal interfere with each other.");

        patternUploadButtonOffsetX = configuration.getInt(
            "buttonOffsetX",
            CATEGORY_BUTTONS,
            patternUploadButtonOffsetX,
            -512,
            512,
            "Horizontal placement of the upload buttons relative to AE2's encode button.");

        patternUploadButtonOffsetY = configuration.getInt(
            "buttonOffsetY",
            CATEGORY_BUTTONS,
            patternUploadButtonOffsetY,
            -512,
            512,
            "Vertical offset of the upload buttons from the pattern terminal encode button.");

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }
}
