package com.yg.neipattern.platform.ae2.encode;

import java.util.ArrayList;
import java.util.List;

import com.yg.neipattern.recipe.DraftStack;
import com.yg.neipattern.recipe.EncodeRecipe;
import com.yg.neipattern.recipe.PageDescriptor;

/**
 * Chooses which alternative of an "any of these" slot the pattern should carry.
 *
 * <p>
 * With the option on, a slot that offers several representatives gets the first one the network already knows how to
 * make; a slot whose alternatives the network cannot make at all keeps the one NEI is drawing, because that is what the
 * player is looking at. Encoding, the presence colour and the preview all run this same step, so the button can never
 * predict a pattern other than the one a click would write.
 * </p>
 */
public final class EncodePolicy {

    private EncodePolicy() {}

    /** The representative this slot should be encoded with. */
    public static DraftStack choose(PageDescriptor.Slot slot, PatternPresence.Catalog catalog, boolean craftableFirst) {
        if (slot == null || slot.candidates.isEmpty()) return DraftStack.empty();
        DraftStack shown = slot.shown();
        if (!craftableFirst || slot.candidates.size() < 2) return shown;
        for (DraftStack candidate : slot.candidates) {
            if (candidate == null || candidate.isEmpty()) continue;
            if (catalog.canMake(PageDescriptor.token(candidate))) return candidate;
        }
        return shown;
    }

    /**
     * Rewrites a draft's ingredient slots in place.
     *
     * <p>
     * A descriptor that no longer lines up with the draft (the page changed between the descriptor and the request)
     * rewrites nothing: writing a pattern out of mismatched slots would be worse than writing what the player saw.
     * </p>
     */
    public static boolean apply(EncodeRecipe draft, PageDescriptor page, PatternPresence.Catalog catalog,
        boolean craftableFirst) {
        if (draft == null || page == null || catalog == null) return false;
        if (page.crafting != draft.crafting) return false;
        if (page.inputs.size() != draft.inputs.size() || page.outputs.size() != draft.outputs.size()) return false;
        List<DraftStack> inputs = new ArrayList<>(draft.inputs);
        for (int index = 0; index < inputs.size(); index++) {
            PageDescriptor.Slot slot = page.inputs.get(index);
            if (slot.candidates.size() < 2) continue;
            DraftStack chosen = choose(slot, catalog, craftableFirst);
            if (!chosen.isEmpty()) inputs.set(index, chosen);
        }
        draft.inputs = inputs;
        return true;
    }
}
