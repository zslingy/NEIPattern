package com.yg.neipattern.platform.gt.upload;

import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.yg.neipattern.compat.proghatches.circuit.ProgrammingCircuit;
import com.yg.neipattern.platform.nei.PositionedStacks;
import com.yg.neipattern.recipe.DraftStack;
import com.yg.neipattern.recipe.EncodeRecipe;

import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.IRecipeHandler;
import gregtech.api.util.GTRecipe;
import gregtech.nei.GTNEIDefaultHandler;

/**
 * Reads one GregTech NEI page as pattern contents.
 *
 * <p>
 * The page index belongs to {@code arecipes}, the list NEI is currently showing. GregTech rebuilds that list whenever
 * the pages are narrowed - opening a recipe from "usage" or "recipe for", a voltage filter, a custom filter, the search
 * box - and NEI then pages through the narrowed list, so indexing the category's full cache with a page number picks a
 * different recipe than the one on screen. The cache is also shared by every instance of the handler, so it cannot be
 * used for anything page-relative.
 * </p>
 *
 * <p>
 * Inputs are read from the page's own slots, which mix items and fluids: GregTech keeps a fluid input in the same slot
 * list as the items, drawn as NEI's fluid display, so a slot is read as what it draws. Those slots are also where the
 * alternate-representative ingredient and the slots that overflow the window end up, which is why nothing is read from
 * the recipe's ingredient arrays. Outputs come from the recipe behind the page instead, and only guaranteed ones are
 * written: a by-product would make the pattern wait for something that may never appear.
 * </p>
 */
public final class GtEncodeRecipe {

    private GtEncodeRecipe() {}

    public static boolean isSupported(IRecipeHandler handler) {
        return handler instanceof GTNEIDefaultHandler;
    }

    /**
     * Reads one page, optionally replacing the inputs the recipe keeps with Programmable Hatches' programming circuits.
     *
     * <p>
     * A slot marked "not consumed" carries no count: GregTech draws it with a zero-sized stack, which a pattern can
     * only
     * reproduce as a consumed stack of one. The circuit variant writes the circuit that stands for the item instead, so
     * the machine receives the configuration it needs and the item itself stays wherever the player keeps it. A page
     * with no such input gets one empty circuit instead, which is how a machine is told to clear the configuration a
     * previous pattern left behind. GregTech pages are processing recipes, so the empty circuit is only ever added to a
     * processing pattern, never to a crafting grid.
     * </p>
     */
    public static EncodeRecipe read(IRecipeHandler handler, int recipeIndex, EncodeRecipe.Variant variant) {
        if (!(handler instanceof GTNEIDefaultHandler)) return null;
        GTNEIDefaultHandler.CachedDefaultRecipe cached = page((GTNEIDefaultHandler) handler, recipeIndex);
        if (cached == null || cached.mRecipe == null) return null;
        GTRecipe recipe = cached.mRecipe;
        EncodeRecipe.Variant mode = variant == null ? EncodeRecipe.Variant.PLAIN : variant;

        EncodeRecipe draft = new EncodeRecipe();
        draft.crafting = false;
        if (cached.mInputs != null) for (PositionedStack positioned : cached.mInputs) {
            if (draft.inputs.size() >= EncodeRecipe.MAX_INPUTS) break;
            DraftStack stack = mode.circuits() ? circuitOf(positioned) : null;
            boolean convertedSlot = stack != null;
            if (convertedSlot) draft.converted = true;
            else stack = PositionedStacks.draftOf(positioned, amount(positioned));
            if (stack.isEmpty()) continue;
            draft.inputs.add(stack);
            // A slot turned into a programming circuit has exactly one form; otherwise the page's own group of
            // alternatives is what the buttons reason about.
            draft.inputCandidates.add(
                convertedSlot ? java.util.Collections.singletonList(stack) : PositionedStacks.candidatesOf(positioned));
            draft.inputRects.add(rect(positioned));
        }
        if (mode.circuits() && !draft.converted && draft.inputs.size() < EncodeRecipe.MAX_INPUTS) {
            ItemStack reset = ProgrammingCircuit.empty();
            if (reset != null) {
                DraftStack stack = DraftStack.ofItem(reset);
                draft.inputs.add(0, stack);
                draft.inputCandidates.add(0, java.util.Collections.singletonList(stack));
                // The page draws no slot for it, so it stays unplaced and the highlight skips it.
                draft.inputRects.add(0, null);
                draft.converted = true;
            }
        }
        List<PositionedStack> outputSlots = cached.mOutputs;
        boolean[] usedOutputs = outputSlots == null ? null : new boolean[outputSlots.size()];
        if (recipe.mOutputs != null) for (int index = 0; index < recipe.mOutputs.length; index++) {
            if (draft.outputs.size() >= EncodeRecipe.MAX_OUTPUTS) break;
            ItemStack output = recipe.mOutputs[index];
            if (output == null || output.getItem() == null || output.stackSize <= 0) continue;
            if (chance(recipe.mOutputChances, index) < 10000) continue;
            DraftStack stack = DraftStack.ofItem(output);
            draft.outputs.add(stack);
            draft.outputCandidates.add(java.util.Collections.singletonList(stack));
            draft.outputRects.add(outputRect(outputSlots, usedOutputs, output, null));
        }
        if (recipe.mFluidOutputs != null) for (int index = 0; index < recipe.mFluidOutputs.length; index++) {
            if (draft.outputs.size() >= EncodeRecipe.MAX_OUTPUTS) break;
            FluidStack output = recipe.mFluidOutputs[index];
            if (output == null || output.getFluid() == null || output.amount <= 0) continue;
            if (chance(recipe.mFluidOutputChances, index) < 10000) continue;
            DraftStack stack = DraftStack.ofFluid(output);
            draft.outputs.add(stack);
            draft.outputCandidates.add(java.util.Collections.singletonList(stack));
            draft.outputRects.add(outputRect(outputSlots, usedOutputs, null, output));
        }
        return draft.isEncodable() ? draft : null;
    }

    /**
     * Where the page draws one product, or null when it does not draw it.
     *
     * <p>
     * Products are read from the recipe, which is the only place that says whether one is guaranteed, but only the
     * page's own output slots know where each one is drawn. A slot is matched by what it shows and not by its count:
     * the page limits a drawn stack to what its cell can hold, so the recipe's number and the drawn one rarely agree.
     * A product with no slot of its own - an output that overflowed the window, or a fluid the handler draws outside
     * the slot list - keeps no position at all, and the highlight then leaves it alone rather than painting it onto the
     * page's top-left corner.
     * </p>
     *
     * @param used slots already claimed by an earlier product, so two identical products take two different cells
     */
    private static int[] outputRect(List<PositionedStack> slots, boolean[] used, ItemStack product,
        FluidStack productFluid) {
        if (slots == null || used == null) return null;
        for (int index = 0; index < slots.size(); index++) {
            if (used[index] || !shows(slots.get(index), product, productFluid)) continue;
            used[index] = true;
            return rect(slots.get(index));
        }
        return null;
    }

    /** Whether one page slot draws this product, ignoring the count as the cell shows it. */
    private static boolean shows(PositionedStack slot, ItemStack product, FluidStack productFluid) {
        ItemStack drawn = PositionedStacks.shown(slot);
        if (drawn == null) return false;
        FluidStack fluid = PositionedStacks.fluidOf(drawn);
        if (productFluid != null) return fluid != null && fluid.getFluid() == productFluid.getFluid();
        return fluid == null && product != null
            && drawn.getItem() == product.getItem()
            && drawn.getItemDamage() == product.getItemDamage()
            && ItemStack.areItemStackTagsEqual(drawn, product);
    }

    private static int[] rect(PositionedStack positioned) {
        if (positioned == null) return null;
        return new int[] { positioned.relx, positioned.rely, Math.max(1, positioned.width),
            Math.max(1, positioned.height) };
    }

    /**
     * The page NEI is showing. A page that has not been loaded yet yields nothing, which is the right answer: encoding
     * some other recipe of the category would be worse than encoding nothing.
     */
    private static GTNEIDefaultHandler.CachedDefaultRecipe page(GTNEIDefaultHandler handler, int recipeIndex) {
        List<?> pages = handler.arecipes;
        if (pages == null || recipeIndex < 0 || recipeIndex >= pages.size()) return null;
        Object page = pages.get(recipeIndex);
        return page instanceof GTNEIDefaultHandler.CachedDefaultRecipe ? (GTNEIDefaultHandler.CachedDefaultRecipe) page
            : null;
    }

    /**
     * The amount of one slot. A category that draws every input as a single stack keeps the real count beside the page
     * slot, because the drawn stack is forced to one; that field is the only truthful source there.
     */
    private static int amount(PositionedStack positioned) {
        if (positioned instanceof GTNEIDefaultHandler.FixedPositionedStack) {
            int real = ((GTNEIDefaultHandler.FixedPositionedStack) positioned).realStackSize;
            if (real > 0) return real;
        }
        return PositionedStacks.amount(positioned);
    }

    /**
     * A not-consumed input as the programming circuit that stands for it, or null when the slot stays as it is drawn.
     *
     * <p>
     * A fluid input never converts: a circuit carries an item, so a fluid the recipe keeps has no circuit to stand for
     * it and is left alone.
     * </p>
     */
    private static DraftStack circuitOf(PositionedStack positioned) {
        if (!(positioned instanceof GTNEIDefaultHandler.FixedPositionedStack)) return null;
        GTNEIDefaultHandler.FixedPositionedStack fixed = (GTNEIDefaultHandler.FixedPositionedStack) positioned;
        if (!notConsumed(fixed) || fluid(fixed)) return null;
        ItemStack shown = PositionedStacks.shown(positioned);
        if (shown == null || shown.getItem() == null) return null;
        ItemStack circuit = ProgrammingCircuit.of(shown);
        return circuit == null ? null : DraftStack.ofItem(circuit);
    }

    /**
     * Whether GregTech marks this input as kept rather than consumed.
     *
     * <p>
     * The zero-sized stack is the source of that answer - it is what GregTech itself draws the "NC" badge from - and
     * {@code isNotConsumed} reads it for items and fluids alike. Older GregTech builds have no such method, where the
     * same fact is still readable as "the original count is zero".
     * </p>
     */
    private static boolean notConsumed(GTNEIDefaultHandler.FixedPositionedStack fixed) {
        try {
            return fixed.isNotConsumed();
        } catch (LinkageError olderGregTech) {
            return fixed.realStackSize == 0;
        }
    }

    /**
     * Whether the slot draws a fluid rather than an item; a fluid display keeps a count of one, so this is separate.
     */
    private static boolean fluid(GTNEIDefaultHandler.FixedPositionedStack fixed) {
        try {
            return fixed.isFluid();
        } catch (LinkageError olderGregTech) {
            return false;
        }
    }

    /** A missing chance array means the slot is guaranteed. */
    private static int chance(int[] chances, int index) {
        if (chances == null || index < 0 || index >= chances.length) return 10000;
        return chances[index];
    }
}
