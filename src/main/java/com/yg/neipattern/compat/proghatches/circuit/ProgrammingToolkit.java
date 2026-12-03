package com.yg.neipattern.compat.proghatches.circuit;

import java.lang.reflect.Field;

import cpw.mods.fml.common.Loader;

/**
 * Which mode the carried Programmable Hatches toolkit is in, and whether it is carried at all.
 *
 * <p>
 * The toolkit's mode is the item's damage value: {@code 0} disabled, {@code 1} turn the page's not-consumed inputs into
 * programming circuits, {@code 2} the toolkit's own name for the same thing plus an empty reset circuit. NEIPattern
 * treats both working modes alike - Ctrl always writes the page with circuits, adding the empty one when there is
 * nothing to convert - so the mode only matters as an on/off switch here. It only opens the feature while the item is
 * on
 * the player: Programmable Hatches records the client tick it last saw the item tick, and answers "carried" for ten
 * ticks
 * after that. That tick comes from the item's own update tick, which runs for the player's inventory, the baubles slots
 * and Tinker's armour slots, so all three places count as carrying it.
 * </p>
 *
 * <p>
 * The two public statics are read directly instead of calling the class's own helpers: in this build those helpers log
 * a line on every call, and this answer is needed for every frame the button is hovered. Reading the same three fields
 * reproduces the answer without the logging.
 * </p>
 */
public final class ProgrammingToolkit {

    public static final int DISABLED = 0, CONVERT = 1, CONVERT_AND_RESET = 2;

    private static final String MOD_ID = "programmablehatches";
    private static final String TOOLKIT_CLASS = "reobf.proghatches.item.ItemProgrammingToolkit";
    private static final String MOD_CLASS = "reobf.proghatches.main.MyMod";
    /** Programmable Hatches remembers the item for this many client ticks after it last ticked. */
    private static final long FRESH_TICKS = 10L;

    private static volatile boolean lookedUp;
    private static Field lastTicked, mode, ticker;

    private ProgrammingToolkit() {}

    public static boolean isAvailable() {
        if (!Loader.isModLoaded(MOD_ID)) return false;
        lookup();
        return lastTicked != null && mode != null && ticker != null;
    }

    /** {@link #DISABLED}, {@link #CONVERT} or {@link #CONVERT_AND_RESET}; disabled when nothing is carried. */
    public static int mode() {
        if (!isAvailable()) return DISABLED;
        try {
            int value = mode.getInt(null);
            if (value != CONVERT && value != CONVERT_AND_RESET) return DISABLED;
            long now = ticker.getLong(null);
            long seen = lastTicked.getLong(null);
            return Math.abs(now - seen) <= FRESH_TICKS ? value : DISABLED;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unreadable) {
            return DISABLED;
        }
    }

    private static void lookup() {
        if (lookedUp) return;
        synchronized (ProgrammingToolkit.class) {
            if (lookedUp) return;
            try {
                Class<?> toolkit = Class.forName(TOOLKIT_CLASS);
                lastTicked = toolkit.getField("lastholdingtick");
                mode = toolkit.getField("mode");
                ticker = Class.forName(MOD_CLASS)
                    .getField("ticker");
            } catch (ReflectiveOperationException | LinkageError absent) {
                lastTicked = null;
                mode = null;
                ticker = null;
            }
            lookedUp = true;
        }
    }
}
