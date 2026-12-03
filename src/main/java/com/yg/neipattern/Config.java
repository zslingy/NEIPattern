package com.yg.neipattern;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

public class Config {

    private static final String CATEGORY_GENERAL = "general";
    private static final String CATEGORY_BUTTONS = "buttons";
    private static final String CATEGORY_ENCODE = "nei_encode";

    /** Draw the terminal buttons even when neoecoae is installed (A/B comparison only). */
    public static boolean forceEnableButtons = false;

    /** Horizontal placement of the upload buttons; 51 aligns with the terminal's right-side buttons. */
    public static int patternUploadButtonOffsetX = 51;

    /** Vertical offset of the upload buttons from the pattern terminal encode button. */
    public static int patternUploadButtonOffsetY = 9;

    /** Draw the encode button on NEI recipe pages. */
    public static boolean neiEncodeButton = true;

    /** Write the AE2 "substitute" flag into patterns encoded from a NEI page. */
    public static boolean neiEncodeSubstitution = false;

    /** Show the pattern that would be encoded while the NEI encode button is hovered. */
    public static boolean neiEncodePreview = true;

    /**
     * Let a carried Programmable Hatches toolkit (MK.II) write a GregTech page with programming circuits while Ctrl is
     * held: kept inputs become the circuits that stand for them, and a page without any gets one empty reset circuit.
     */
    public static boolean neiEncodeProgrammingCircuit = true;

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

        neiEncodeButton = configuration.getBoolean(
            "neiEncodeButton",
            CATEGORY_ENCODE,
            neiEncodeButton,
            "Draw the pattern encode button on NEI recipe pages. Clicking it encodes the page into an AE2 pattern "
                + "without opening a pattern terminal; shift-clicking also uploads it to a matching pattern provider.");

        neiEncodeSubstitution = configuration.getBoolean(
            "neiEncodeSubstitution",
            CATEGORY_ENCODE,
            neiEncodeSubstitution,
            "Write AE2's substitute flag into patterns encoded from a NEI page.");

        neiEncodePreview = configuration.getBoolean(
            "neiEncodePreview",
            CATEGORY_ENCODE,
            neiEncodePreview,
            "While the NEI encode button is hovered, show the pattern that would be encoded: the same ingredients, "
                + "fluids and amounts the click writes, laid out like AE2's pattern encoding terminal.");

        neiEncodeProgrammingCircuit = configuration.getBoolean(
            "neiEncodeProgrammingCircuit",
            CATEGORY_ENCODE,
            neiEncodeProgrammingCircuit,
            "While Ctrl is held, a carried Programmable Hatches toolkit MK.II writes the page with programming circuits: "
                + "the inputs a GregTech recipe keeps (the ones NEI badges \"NC\") become the circuits that stand for "
                + "them, and a page with none of them gets one empty reset circuit instead. GregTech pages are "
                + "processing recipes, so this never reaches a crafting grid. Ctrl+Shift writes the converted "
                + "pattern without uploading it.");

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }
}
