package com.yg.neipattern.platform.ae2.crafting;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.helpers.PatternHelper;
import appeng.items.misc.ItemTunnelPattern;
import appeng.me.cache.CraftingGridCache;
import appeng.util.TunnelPatternExpander;

/**
 * Tunnel-pattern helpers on top of AE2's own expander. The upload code only needs to know whether a pattern carries
 * tunnel references and, if so, what the references resolve to on the grid that will receive the pattern.
 */
public final class NativePatternDetails {

    private NativePatternDetails() {}

    public static boolean hasTunnelInputs(IAEStack<?>[] inputs) {
        if (inputs != null) for (IAEStack<?> input : inputs) if (input instanceof IAEItemStack
            && ItemTunnelPattern.isTunnelPattern(((IAEItemStack) input).getItemStack())) return true;
        return false;
    }

    /** AE2's expansion and condensation; null when the pattern references a definition this grid cannot resolve. */
    public static IAEStack<?>[] expandInputs(ICraftingPatternDetails pattern, CraftingGridCache cache,
        boolean condensed) {
        IAEStack<?>[] inputs = condensed ? pattern.getCondensedAEInputs() : pattern.getAEInputs();
        if (pattern.isCraftable() || cache == null || !hasTunnelInputs(inputs)) return inputs;
        var expanded = TunnelPatternExpander.expandInputs(inputs, cache, null);
        if (expanded == null) return null;
        IAEStack<?>[] result = expanded.toArray(new IAEStack<?>[0]);
        return condensed ? PatternHelper.convertToCondensedAEList(result) : result;
    }
}
