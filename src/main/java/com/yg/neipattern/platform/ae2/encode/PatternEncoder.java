package com.yg.neipattern.platform.ae2.encode;

import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.yg.neipattern.recipe.DraftStack;
import com.yg.neipattern.recipe.EncodeRecipe;

import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;

/**
 * Encodes one NEI page into an AE2 pattern through {@link StubPatternTerminal}.
 *
 * <p>
 * The blank pattern is reserved first and only spent after AE2 reports success, so a rejected recipe, an exhausted
 * network or a full terminal slot never costs the player a blank.
 * </p>
 */
public final class PatternEncoder {

    public static final String ERROR_NO_BLANK = "chat.neipattern.encode.no_blank";
    public static final String ERROR_FAILED = "chat.neipattern.encode.failed";

    /** A pattern terminal with no network behind it still encodes; it simply cannot pay for anything. */
    private static final IEnergySource UNMETERED = (amount, mode, multiplier) -> amount;

    private PatternEncoder() {}

    public static final class Result {

        public final ItemStack pattern;
        public final String error;

        private Result(ItemStack pattern, String error) {
            this.pattern = pattern;
            this.error = error;
        }

        public boolean succeeded() {
            return pattern != null;
        }
    }

    public static Result encode(EntityPlayerMP player, EncodeRecipe draft, IGrid grid, BaseActionSource actionSource,
        boolean substitution, boolean beSubstitution) {
        if (draft == null || !draft.isEncodable()) return new Result(null, ERROR_FAILED);
        BlankPatterns.Source blank = BlankPatterns.find(player, grid, actionSource);
        if (blank == null) return new Result(null, ERROR_NO_BLANK);

        int inputs = draft.crafting ? 9 : trimmed(draft.inputs);
        int outputs = draft.crafting ? 1 : Math.max(1, trimmed(draft.outputs));
        if (inputs < 1) return new Result(null, ERROR_FAILED);
        StubPatternTerminal terminal = new StubPatternTerminal(inputs, outputs);
        terminal.setCraftingRecipe(draft.crafting);
        // The two switches the recipe page shows; they are the pattern terminal's own flags, not a NEIPattern setting.
        terminal.setSubstitution(substitution);
        terminal.setCanBeSubstitution(beSubstitution);
        for (int slot = 0; slot < inputs; slot++) {
            DraftStack stack = slot < draft.inputs.size() ? draft.inputs.get(slot) : null;
            if (stack == null || stack.isEmpty()) continue;
            terminal.setInput(slot, stack.toAE());
        }
        if (!draft.crafting) for (int slot = 0; slot < outputs; slot++) {
            DraftStack stack = slot < draft.outputs.size() ? draft.outputs.get(slot) : null;
            if (stack == null || stack.isEmpty()) continue;
            terminal.setOutput(slot, stack.toAE());
        }
        if (blank.blank != null) terminal.reserveBlank(blank.blank);

        // Only a network-sourced blank is paid for inside AE2's encode; a reserved slot blank needs no item monitor.
        IEnergySource energy = energy(grid);
        boolean encoded;
        try {
            encoded = terminal.encode(
                energy,
                blank.fromNetwork() ? BlankPatterns.monitor(grid) : null,
                actionSource,
                player.getCommandSenderName(),
                player.worldObj);
        } catch (RuntimeException | LinkageError rejected) {
            return new Result(null, ERROR_FAILED);
        }
        ItemStack pattern = encoded ? terminal.encodedOutput() : null;
        if (pattern == null || !(pattern.getItem() instanceof ICraftingPatternItem))
            return new Result(null, ERROR_FAILED);
        blank.spend();
        ItemStack copy = pattern.copy();
        copy.stackSize = Math.max(1, copy.stackSize);
        return new Result(copy, null);
    }

    /** Drops the empty tail of an ingredient list: AE2 keeps the slots it is given, so a long padded list is waste. */
    private static int trimmed(List<DraftStack> stacks) {
        int last = stacks.size();
        while (last > 0 && stacks.get(last - 1)
            .isEmpty()) last--;
        return last;
    }

    private static IEnergySource energy(IGrid grid) {
        if (grid == null) return UNMETERED;
        try {
            IEnergyGrid cache = grid.getCache(IEnergyGrid.class);
            return cache == null ? UNMETERED : cache;
        } catch (RuntimeException unavailable) {
            return UNMETERED;
        }
    }
}
