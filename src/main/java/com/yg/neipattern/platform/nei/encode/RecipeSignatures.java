package com.yg.neipattern.platform.nei.encode;

import java.util.HashMap;
import java.util.Map;

import com.yg.neipattern.recipe.EncodeRecipe;
import com.yg.neipattern.recipe.PatternSignature;

import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.IRecipeHandler;

/**
 * Signature of the recipe currently drawn on a page, cached for a moment.
 *
 * <p>
 * NEI draws every frame, and reading a page into stacks allocates, so the signature is computed once per page and
 * refreshed on a short timer to follow ingredient cycling. The cache is dropped as soon as the handler, the page or
 * the recipe type changes.
 * </p>
 */
public final class RecipeSignatures {

    /** How long a computed signature stays valid; NEI cycles alternatives about once per second. */
    private static final long LIFETIME_MILLIS = 500L;

    private static IRecipeHandler handler;
    private static int page = -1, type = -1;
    private static long builtAt;
    private static final Map<Integer, Long> SIGNATURES = new HashMap<>();

    private RecipeSignatures() {}

    public static long of(GuiRecipe<?> gui, int recipeIndex) {
        if (gui == null) return PatternSignature.NONE;
        IRecipeHandler current = gui.getHandler();
        if (current == null) return PatternSignature.NONE;
        long now = System.currentTimeMillis();
        if (current != handler || gui.page != page || gui.recipetype != type || now - builtAt > LIFETIME_MILLIS) {
            clear(current, gui.page, gui.recipetype, now);
        }
        Long cached = SIGNATURES.get(recipeIndex);
        if (cached != null) return cached;
        long signature = compute(current, recipeIndex);
        SIGNATURES.put(recipeIndex, signature);
        return signature;
    }

    private static void clear(IRecipeHandler current, int newPage, int newType, long now) {
        handler = current;
        page = newPage;
        type = newType;
        builtAt = now;
        SIGNATURES.clear();
    }

    private static long compute(IRecipeHandler handler, int recipeIndex) {
        EncodeRecipe draft;
        try {
            draft = NeiRecipeReader.read(handler, recipeIndex);
        } catch (RuntimeException | LinkageError unreadable) {
            return PatternSignature.NONE;
        }
        return draft == null ? PatternSignature.NONE : PatternSignature.ofRecipe(draft);
    }
}
