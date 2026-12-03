package com.yg.neipattern.platform.ae2.encode;

import java.util.ArrayList;
import java.util.List;

import com.yg.neipattern.recipe.DraftStack;
import com.yg.neipattern.recipe.EncodeRecipe;
import com.yg.neipattern.recipe.PageDescriptor;

/**
 * Chooses which alternative of an "any of these" slot the page should carry.
 *
 * <p>
 * With the option on, a slot that offers several representatives gets the first one the network already knows how to
 * make; a slot whose alternatives the network cannot make at all keeps the one NEI is drawing, because that is what the
 * player is looking at. The answer is an index into the slot's own list of alternatives, not a stack: the client draws
 * that alternative in the slot and the server writes it into the pattern, so the page, the preview and a click can
 * never disagree about which representative is meant.
 * </p>
 */
public final class EncodePolicy {

    /** No alternative to prefer: the slot keeps the representative the page is drawing. */
    public static final int NONE = -1;

    private EncodePolicy() {}

    /**
     * The index of the alternative this slot should be shown and encoded with, or {@link #NONE}.
     *
     * <p>
     * The page's own representative wins when the network can make it, so a page whose shown alternative is craftable
     * looks and encodes exactly as it always did. Only a page cycling through an alternative the network cannot make
     * gets a different one.
     * </p>
     */
    public static int preferredIndex(PageDescriptor.Slot slot, PatternPresence.Catalog catalog,
        boolean craftableFirst) {
        if (slot == null || catalog == null || slot.candidates.isEmpty()) return NONE;
        if (!craftableFirst || slot.candidates.size() < 2) return NONE;
        for (int index = 0; index < slot.candidates.size(); index++) {
            DraftStack candidate = slot.candidates.get(index);
            if (candidate == null || candidate.isEmpty()) continue;
            if (catalog.canMake(PageDescriptor.token(candidate))) return index;
        }
        return NONE;
    }

    /** The representative this slot should be encoded with. */
    public static DraftStack choose(PageDescriptor.Slot slot, PatternPresence.Catalog catalog, boolean craftableFirst) {
        if (slot == null || slot.candidates.isEmpty()) return DraftStack.empty();
        int index = preferredIndex(slot, catalog, craftableFirst);
        return index == NONE ? slot.shown() : slot.candidates.get(index);
    }

    /**
     * Rewrites a draft's ingredient slots in place and reports how many of them changed.
     *
     * <p>
     * A descriptor that no longer lines up with the draft (the page changed between the descriptor and the request)
     * rewrites nothing: writing a pattern out of mismatched slots would be worse than writing what the player saw.
     * </p>
     *
     * @return the number of slots whose representative is not the one the page was drawing
     */
    public static int apply(EncodeRecipe draft, PageDescriptor page, PatternPresence.Catalog catalog,
        boolean craftableFirst) {
        if (draft == null || page == null || catalog == null) return 0;
        if (page.crafting != draft.crafting) return 0;
        if (page.inputs.size() != draft.inputs.size() || page.outputs.size() != draft.outputs.size()) return 0;
        List<DraftStack> inputs = new ArrayList<>(draft.inputs);
        int replaced = 0;
        for (int index = 0; index < inputs.size(); index++) {
            PageDescriptor.Slot slot = page.inputs.get(index);
            int preferred = preferredIndex(slot, catalog, craftableFirst);
            if (preferred == NONE) continue;
            DraftStack chosen = slot.candidates.get(preferred);
            if (chosen == null || chosen.isEmpty()) continue;
            if (!PageDescriptor.token(chosen)
                .equals(PageDescriptor.token(inputs.get(index)))) replaced++;
            inputs.set(index, chosen);
        }
        draft.inputs = inputs;
        return replaced;
    }
}
