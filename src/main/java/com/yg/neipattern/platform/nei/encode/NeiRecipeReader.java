package com.yg.neipattern.platform.nei.encode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;

import com.yg.neipattern.platform.gt.NativeGregTech;
import com.yg.neipattern.platform.gt.upload.GtEncodeRecipe;
import com.yg.neipattern.platform.nei.NeiCategoryInfo;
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

    /** Null when the page cannot be read as a pattern; the caller reports that as a failed action. */
    public static EncodeRecipe read(IRecipeHandler handler, int recipeIndex) {
        if (handler == null || !hasRecipe(handler, recipeIndex)) return null;
        EncodeRecipe draft = new EncodeRecipe();
        NeiCategoryInfo.Route route = NeiCategoryInfo.route(handler, recipeIndex);
        draft.recipeMapId = route.map;
        draft.circuit = route.circuit;
        draft.category = NeiCategoryInfo.category(handler);
        draft.categoryId = NeiCategoryInfo.categoryId(handler, route.map);
        draft.machineTypes = NeiCategoryInfo.machineTypes(handler, route.map);

        if (NativeGregTech.isAvailable() && GtEncodeRecipe.isSupported(handler)) {
            EncodeRecipe gregTech = GtEncodeRecipe.read(handler, recipeIndex);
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
        if (isCrafting(handler)) {
            List<DraftStack> grid = grid(inputs);
            if (grid != null) {
                draft.crafting = true;
                draft.inputs = grid;
                for (PositionedStack result : results(handler, recipeIndex)) draft.outputs.add(itemOf(result));
                return draft.isEncodable() ? draft : null;
            }
        }
        if (inputs != null) for (PositionedStack positioned : inputs) {
            if (draft.inputs.size() >= EncodeRecipe.MAX_INPUTS) break;
            draft.inputs.add(stackOf(positioned));
        }
        for (PositionedStack result : results(handler, recipeIndex)) {
            if (draft.outputs.size() >= EncodeRecipe.MAX_OUTPUTS) break;
            DraftStack stack = stackOf(result);
            if (!stack.isEmpty()) draft.outputs.add(stack);
        }
        return draft.isEncodable() ? draft : null;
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
     */
    private static List<DraftStack> grid(List<PositionedStack> inputs) {
        if (inputs == null || inputs.isEmpty()) return null;
        TreeSet<Integer> columns = new TreeSet<>();
        TreeSet<Integer> rows = new TreeSet<>();
        for (PositionedStack positioned : inputs) {
            if (positioned == null) continue;
            columns.add(positioned.relx);
            rows.add(positioned.rely);
        }
        if (columns.isEmpty() || columns.size() > 3 || rows.size() > 3) return null;
        DraftStack[] slots = new DraftStack[9];
        for (PositionedStack positioned : inputs) {
            if (positioned == null) continue;
            DraftStack stack = stackOf(positioned);
            if (stack.isEmpty()) continue;
            int slot = rows.headSet(positioned.rely)
                .size() * 3 + columns.headSet(positioned.relx)
                    .size();
            if (slot < 0 || slot >= slots.length || slots[slot] != null) continue;
            slots[slot] = stack;
        }
        List<DraftStack> result = new ArrayList<>(9);
        for (DraftStack slot : slots) result.add(slot == null ? DraftStack.empty() : slot);
        return result;
    }

    private static DraftStack stackOf(PositionedStack positioned) {
        if (positioned == null) return DraftStack.empty();
        ItemStack shown = positioned.item;
        if (shown == null && positioned.items != null)
            for (ItemStack candidate : positioned.items) if (candidate != null && candidate.getItem() != null) {
                shown = candidate;
                break;
            }
        if (shown == null || shown.getItem() == null) return DraftStack.empty();
        FluidStack fluid = fluidOf(shown);
        if (fluid != null) return DraftStack.ofFluid(fluid);
        return DraftStack.ofItem(shown);
    }

    private static DraftStack itemOf(PositionedStack positioned) {
        if (positioned == null) return DraftStack.empty();
        ItemStack shown = positioned.item;
        if (shown == null && positioned.items != null)
            for (ItemStack candidate : positioned.items) if (candidate != null && candidate.getItem() != null) {
                shown = candidate;
                break;
            }
        return shown == null ? DraftStack.empty() : DraftStack.ofItem(shown);
    }

    /**
     * NEI and Neo ECO draw a fluid as a pseudo item. Only those two display items are unpacked: a filled bucket or a
     * fluid cell is a real item ingredient and must stay one.
     */
    private static FluidStack fluidOf(ItemStack stack) {
        Item item = stack.getItem();
        if (!(item instanceof IFluidContainerItem)) return null;
        boolean display = item == codechicken.nei.item.ItemFluidDisplay.INSTANCE
            || "cn.dancingsnow.neoecoae.platform.minecraft.FluidDisplayItem".equals(
                item.getClass()
                    .getName());
        if (!display) return null;
        try {
            FluidStack fluid = ((IFluidContainerItem) item).getFluid(stack);
            return fluid == null || fluid.getFluid() == null || fluid.amount <= 0 ? null : fluid;
        } catch (RuntimeException unreadable) {
            return null;
        }
    }
}
