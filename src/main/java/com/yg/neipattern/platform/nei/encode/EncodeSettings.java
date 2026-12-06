package com.yg.neipattern.platform.nei.encode;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;

import net.minecraft.client.Minecraft;

import com.yg.neipattern.Config;
import com.yg.neipattern.NEIPattern;
import com.yg.neipattern.platform.ae2.encode.TerminalOptions;
import com.yg.neipattern.platform.network.NeiEncodePackets;

/**
 * The six switches drawn on a recipe page.
 *
 * <p>
 * The four page switches are this client's own preferences: whether the colour respects which alternative NEI is
 * cycling through, whether an ingredient the network can make should be preferred when encoding, whether such
 * ingredients are highlighted on the page, and whether hovering the encode button stops the page from rotating. The
 * two terminal switches are not preferences at all - they mirror the pattern terminal the player has, and only remember
 * the last value so a page encoded without a terminal beside you still behaves the way you left it.
 * </p>
 */
public final class EncodeSettings {

    public static final byte REFINE = 0, CRAFTABLE_FIRST = 1, HIGHLIGHT = 2, SUBSTITUTION = 3, BE_SUBSTITUTION = 4,
        PAUSE_CYCLING = 5;
    public static final byte COUNT = 6;

    private static final String FILE_NAME = "neipattern-client.properties";
    private static final String KEY_REFINE = "refineAlternatives";
    private static final String KEY_CRAFTABLE_FIRST = "preferCraftable";
    private static final String KEY_HIGHLIGHT = "highlightCraftable";
    private static final String KEY_SUBSTITUTION = "substitution";
    private static final String KEY_BE_SUBSTITUTION = "beSubstitution";
    private static final String KEY_PAUSE_CYCLING = "pauseCyclingOnHover";

    /** Off by default: a page is blue as soon as the network holds it, whatever NEI is cycling through. */
    private static boolean refine;
    private static boolean craftableFirst = true;
    private static boolean highlight = true;
    private static boolean substitution;
    private static boolean beSubstitution;
    /** On by default: hovering the encode button is the moment the page has to stop moving under the pointer. */
    private static boolean pauseCycling = true;
    private static boolean loaded;

    private EncodeSettings() {}

    public static boolean refine() {
        load();
        return refine;
    }

    public static boolean craftableFirst() {
        load();
        return craftableFirst;
    }

    public static boolean highlight() {
        load();
        return highlight;
    }

    /**
     * Whether hovering the encode button freezes NEI's cycling of the page's alternative ingredients.
     *
     * <p>
     * The point is not decoration: a page that keeps rotating while the pointer rests on its button shows one material
     * and encodes another a moment later. Freezing it makes "what you see is what gets written" true without turning
     * NEI's own setting on, which would also stop the page whenever the pointer happens to lie over an ingredient.
     * </p>
     */
    public static boolean pauseCycling() {
        load();
        return pauseCycling;
    }

    public static boolean on(byte button) {
        load();
        switch (button) {
            case REFINE:
                return refine;
            case CRAFTABLE_FIRST:
                return craftableFirst;
            case HIGHLIGHT:
                return highlight;
            case SUBSTITUTION:
                return effective().substitution;
            case BE_SUBSTITUTION:
                return effective().beSubstitution;
            case PAUSE_CYCLING:
                return pauseCycling;
            default:
                return false;
        }
    }

    /** The two terminal switches as they apply right now: the terminal's own value, or the last one seen. */
    public static TerminalOptions.Values effective() {
        load();
        TerminalOptions.Values values = TerminalOptions.read(Minecraft.getMinecraft().thePlayer);
        if (values.fromTerminal) return values;
        return new TerminalOptions.Values(substitution, beSubstitution, false);
    }

    /** All six states in one read, in the order the row draws them: a draw pass asks about every button on the page. */
    public static boolean[] states() {
        load();
        TerminalOptions.Values values = effective();
        return new boolean[] { refine, craftableFirst, highlight, values.substitution, values.beSubstitution,
            pauseCycling };
    }

    public static void toggle(byte button) {
        load();
        switch (button) {
            case REFINE:
                refine = !refine;
                // The question the server was asked just changed shape; old answers must not colour the next page.
                NeiEncodeClient.invalidateAnswers();
                break;
            case CRAFTABLE_FIRST:
                craftableFirst = !craftableFirst;
                NeiEncodeClient.invalidateAnswers();
                break;
            case HIGHLIGHT:
                highlight = !highlight;
                break;
            case PAUSE_CYCLING:
                pauseCycling = !pauseCycling;
                // Nothing was asked of the server, so the only effect is on the next frame's freeze check: turning the
                // switch off lets a page that is already frozen start cycling again at once.
                break;
            case SUBSTITUTION:
                toggleTerminal(button);
                return;
            case BE_SUBSTITUTION:
                toggleTerminal(button);
                return;
            default:
                return;
        }
        save();
    }

    /**
     * Flips one of the terminal's own switches.
     *
     * <p>
     * The value the page shows is the terminal's, so the flip is computed from that and not from the remembered value.
     * Writing it back to the terminal is what makes the terminal's own button move too; when no terminal is around,
     * only the remembered value changes, which is what the next encode will use.
     * </p>
     */
    private static void toggleTerminal(byte button) {
        TerminalOptions.Values values = TerminalOptions.read(Minecraft.getMinecraft().thePlayer);
        boolean next = button == SUBSTITUTION ? !values.substitution : !values.beSubstitution;
        if (button == SUBSTITUTION) substitution = next;
        else beSubstitution = next;
        save();
        if (values.fromTerminal) NeiEncodePackets.terminalToggle(new NeiEncodePackets.TerminalToggle(button, next));
    }

    /** Request flag bits for this client's current switches. */
    public static byte flags() {
        load();
        TerminalOptions.Values values = effective();
        byte flags = 0;
        if (refine) flags |= NeiEncodePackets.FLAG_REFINE;
        if (craftableFirst) flags |= NeiEncodePackets.FLAG_CRAFTABLE_FIRST;
        if (values.substitution) flags |= NeiEncodePackets.FLAG_SUBSTITUTION;
        if (values.beSubstitution) flags |= NeiEncodePackets.FLAG_BE_SUBSTITUTION;
        return flags;
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        // A fresh install follows the mod's config for the two terminal switches, so behaviour is unchanged until a
        // terminal answers.
        substitution = Config.neiEncodeSubstitution;
        File file = file();
        if (file == null || !file.isFile()) return;
        Properties properties = new Properties();
        try (FileInputStream in = new FileInputStream(file)) {
            properties.load(in);
        } catch (IOException unreadable) {
            return;
        }
        refine = Boolean.parseBoolean(properties.getProperty(KEY_REFINE, Boolean.toString(refine)));
        craftableFirst = Boolean
            .parseBoolean(properties.getProperty(KEY_CRAFTABLE_FIRST, Boolean.toString(craftableFirst)));
        highlight = Boolean.parseBoolean(properties.getProperty(KEY_HIGHLIGHT, Boolean.toString(highlight)));
        pauseCycling = Boolean.parseBoolean(properties.getProperty(KEY_PAUSE_CYCLING, Boolean.toString(pauseCycling)));
        substitution = Boolean.parseBoolean(properties.getProperty(KEY_SUBSTITUTION, Boolean.toString(substitution)));
        beSubstitution = Boolean
            .parseBoolean(properties.getProperty(KEY_BE_SUBSTITUTION, Boolean.toString(beSubstitution)));
    }

    private static void save() {
        File file = file();
        if (file == null) return;
        Properties properties = new Properties();
        properties.setProperty(KEY_REFINE, Boolean.toString(refine));
        properties.setProperty(KEY_CRAFTABLE_FIRST, Boolean.toString(craftableFirst));
        properties.setProperty(KEY_HIGHLIGHT, Boolean.toString(highlight));
        properties.setProperty(KEY_PAUSE_CYCLING, Boolean.toString(pauseCycling));
        properties.setProperty(KEY_SUBSTITUTION, Boolean.toString(substitution));
        properties.setProperty(KEY_BE_SUBSTITUTION, Boolean.toString(beSubstitution));
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return;
        try (FileOutputStream out = new FileOutputStream(file)) {
            properties.store(out, "NEIPattern recipe page switches");
        } catch (IOException unwritable) {
            NEIPattern.LOG.warn("Could not save the recipe page switches", unwritable);
        }
    }

    private static File file() {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft == null || minecraft.mcDataDir == null) return null;
        return new File(new File(minecraft.mcDataDir, "config"), FILE_NAME);
    }
}
