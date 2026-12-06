package com.yg.neipattern.platform.nei.encode;

import codechicken.nei.recipe.widget.RecipeWidget;

/**
 * Tells NEI which page has to stop rotating its alternative ingredients because the pointer is on its encode button.
 *
 * <p>
 * NEI advances a page's "any of these" slot on its own timer, so the material under the pointer changes while the
 * player is aiming at the button: the page shows one alternative and a click can encode another. Freezing the page for
 * as long as the pointer rests on the button removes that window without touching NEI's own setting, which would also
 * freeze every page the pointer merely lies over.
 * </p>
 *
 * <p>
 * The answer is published by the draw pass, because that is the only place that knows the button's rectangle, and it is
 * read from {@code RecipeWidget}'s own cycle decision. A published hit expires quickly: a closed GUI - or one that
 * stopped drawing - must not leave every page frozen.
 * </p>
 */
public final class RecipeCycleFreeze {

    /** How long a published hit counts. The draw pass republishes it many times a second while the GUI is open. */
    private static final long LIFETIME_MILLIS = 250L;

    /** The page whose encode button is under the pointer, or -1. */
    private static int recipeIndex = -1;
    private static long publishedAt;

    private RecipeCycleFreeze() {}

    /**
     * Records the page whose encode button the pointer is on, or -1 when it is on none.
     *
     * <p>
     * Called from the draw pass before any of its own guards, so a frame that stops drawing the buttons also clears the
     * hit instead of freezing the last page forever.
     * </p>
     */
    public static void publish(int index) {
        recipeIndex = index;
        publishedAt = System.currentTimeMillis();
    }

    /**
     * Whether this page must hold still right now.
     *
     * <p>
     * Only the page that owns the hovered button is frozen: the other pages on screen are being looked at, not aimed
     * at, and stopping all of them would make the whole panel feel stuck.
     * </p>
     */
    public static boolean frozen(Object widget) {
        if (!(widget instanceof RecipeWidget)) return false;
        if (!EncodeSettings.pauseCycling()) return false;
        int index = hoveredIndex();
        if (index < 0) return false;
        try {
            return ((RecipeWidget) widget).containsRecipeIndex(index);
        } catch (RuntimeException | LinkageError unreadable) {
            // A widget that refuses the question keeps cycling; that is the state before this switch existed.
            return false;
        }
    }

    private static int hoveredIndex() {
        if (System.currentTimeMillis() - publishedAt > LIFETIME_MILLIS) return -1;
        return recipeIndex;
    }
}
