package com.yg.neipattern.platform.nei.encode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

import net.minecraft.item.ItemStack;

import com.yg.neipattern.platform.gt.NativeGregTech;
import com.yg.neipattern.platform.gt.upload.GtEncodeRecipe;
import com.yg.neipattern.platform.nei.NeiCategoryInfo;
import com.yg.neipattern.platform.nei.PositionedStacks;
import com.yg.neipattern.recipe.DraftStack;
import com.yg.neipattern.recipe.EncodeRecipe;

import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.ShapedRecipeHandler;
import codechicken.nei.recipe.ShapelessRecipeHandler;

/**
 * Turns the NEI page under the mouse into pattern contents.
 *
 * <p>
 * GregTech pages are read exactly from the recipe behind them; every other page is read from the slots NEI draws, one
 * visible alternative per slot. Crafting-table pages keep their 3x3 layout, because a shaped pattern encodes where each
 * ingredient sits, not just what it is.
 * </p>
 */
public final class NeiRecipeReader {

    private NeiRecipeReader() {}

    /** Cheap check used while drawing: does this page have both an ingredient and a result? */
    public static boolean hasRecipe(IRecipeHandler handler, int recipeIndex) {
        if (handler == null || recipeIndex < 0) return false;
        try {
            if (recipeIndex >= handler.numRecipes()) return false;
            List<PositionedStack> inputs = handler.getIngredientStacks(recipeIndex);
            if (inputs == null || inputs.isEmpty()) return false;
            return !results(handler, recipeIndex).isEmpty();
        } catch (RuntimeException | LinkageError unreadable) {
            return false;
        }
    }

    /**
     * Null when the page cannot be read as a pattern; the caller reports that as a failed action.
     *
     * <p>
     * The variant only reaches GregTech pages, which are the ones that mark an input as kept instead of consumed. Every
     * other handler is read from the slots NEI draws, where such a mark does not exist.
     * </p>
     */
    public static EncodeRecipe read(IRecipeHandler handler, int recipeIndex, EncodeRecipe.Variant variant) {
        if (handler == null || !hasRecipe(handler, recipeIndex)) return null;
        EncodeRecipe draft = new EncodeRecipe();
        NeiCategoryInfo.Route route = NeiCategoryInfo.route(handler, recipeIndex);
        draft.recipeMapId = route.map;
        draft.circuit = route.circuit;
        draft.category = NeiCategoryInfo.category(handler);
        draft.categoryId = NeiCategoryInfo.categoryId(handler, route.map);
        draft.machineTypes = NeiCategoryInfo.machineTypes(handler, route.map);

        if (NativeGregTech.isAvailable() && GtEncodeRecipe.isSupported(handler)) {
            EncodeRecipe gregTech = GtEncodeRecipe.read(handler, recipeIndex, variant);
            if (gregTech != null) {
                gregTech.recipeMapId = draft.recipeMapId;
                gregTech.category = draft.category;
                gregTech.categoryId = draft.categoryId;
                gregTech.machineTypes = draft.machineTypes;
                gregTech.circuit = draft.circuit;
                return gregTech;
            }
        }

        List<PositionedStack> inputs = handler.getIngredientStacks(recipeIndex);
        if (isCrafting(handler) && fillCraftingGrid(draft, inputs)) {
            draft.crafting = true;
            for (PositionedStack result : results(handler, recipeIndex)) addOutput(draft, result);
            return draft.isEncodable() ? draft : null;
        }
        if (inputs != null) for (PositionedStack positioned : inputs) {
            if (draft.inputs.size() >= EncodeRecipe.MAX_INPUTS) break;
            addInput(draft, positioned);
        }
        for (PositionedStack result : results(handler, recipeIndex)) {
            if (draft.outputs.size() >= EncodeRecipe.MAX_OUTPUTS) break;
            addOutput(draft, result);
        }
        return draft.isEncodable() ? draft : null;
    }

    /** One generic input slot: what NEI draws, plus the whole group it cycles through. */
    private static void addInput(EncodeRecipe draft, PositionedStack positioned) {
        int amount = PositionedStacks.amount(positioned);
        draft.inputs.add(PositionedStacks.draftOf(positioned, amount));
        draft.inputCandidates.add(PositionedStacks.candidatesOf(positioned));
        draft.inputRects.add(rect(positioned));
    }

    /** One result slot; a page can draw several. */
    private static void addOutput(EncodeRecipe draft, PositionedStack positioned) {
        draft.outputs.add(itemOf(positioned));
        draft.outputCandidates.add(PositionedStacks.candidatesOf(positioned));
        draft.outputRects.add(rect(positioned));
    }

    /** Null when the page gives no position, which keeps the slot unpainted instead of at the page origin. */
    private static int[] rect(PositionedStack positioned) {
        if (positioned == null) return null;
        return new int[] { positioned.relx, positioned.rely, Math.max(1, positioned.width),
            Math.max(1, positioned.height) };
    }

    private static boolean isCrafting(IRecipeHandler handler) {
        return handler instanceof ShapedRecipeHandler || handler instanceof ShapelessRecipeHandler;
    }

    private static List<PositionedStack> results(IRecipeHandler handler, int recipeIndex) {
        List<PositionedStack> stacks = handler.getResultStacks(recipeIndex);
        if (stacks != null && !stacks.isEmpty()) return stacks;
        PositionedStack single = handler.getResultStack(recipeIndex);
        return single == null ? Collections.emptyList() : Collections.singletonList(single);
    }

    /**
     * Places the ingredients of a crafting page into AE2's 3x3 grid by clustering their page coordinates, so no NEI
     * layout constant is hard-coded. Anything wider or taller than three rows or columns is not a crafting grid.
     *
     * <p>
     * Each grid cell keeps the whole group of alternatives its slot cycles through, so the buttons can still treat a
     * cell as "any of these" while the pattern keeps the position the shaped recipe needs.
     * </p>
     */
    private static boolean fillCraftingGrid(EncodeRecipe draft, List<PositionedStack> inputs) {
        if (inputs == null || inputs.isEmpty()) return false;
        TreeSet<Integer> columns = new TreeSet<>();
        TreeSet<Integer> rows = new TreeSet<>();
        for (PositionedStack positioned : inputs) {
            if (positioned == null) continue;
            columns.add(positioned.relx);
            rows.add(positioned.rely);
        }
        if (columns.isEmpty() || columns.size() > 3 || rows.size() > 3) return false;
        DraftStack[] slots = new DraftStack[9];
        List<DraftStack>[] candidates = new List[9];
        int[][] rects = new int[9][];
        for (PositionedStack positioned : inputs) {
            if (positioned == null) continue;
            int amount = PositionedStacks.amount(positioned);
            DraftStack stack = PositionedStacks.draftOf(positioned, amount);
            if (stack.isEmpty()) continue;
            int slot = rows.headSet(positioned.rely)
                .size() * 3 + columns.headSet(positioned.relx)
                    .size();
            if (slot < 0 || slot >= slots.length || slots[slot] != null) continue;
            slots[slot] = stack;
            candidates[slot] = PositionedStacks.candidatesOf(positioned);
            rects[slot] = rect(positioned);
        }
        for (int slot = 0; slot < slots.length; slot++) {
            draft.inputs.add(slots[slot] == null ? DraftStack.empty() : slots[slot]);
            draft.inputCandidates.add(candidates[slot] == null ? new ArrayList<>() : candidates[slot]);
            draft.inputRects.add(rects[slot]);
        }
        return true;
    }

    /** A crafting result is always an item, even when the page draws it through a display. */
    private static DraftStack itemOf(PositionedStack positioned) {
        ItemStack shown = PositionedStacks.shown(positioned);
        return shown == null ? DraftStack.empty() : DraftStack.ofItem(shown);
    }
}
