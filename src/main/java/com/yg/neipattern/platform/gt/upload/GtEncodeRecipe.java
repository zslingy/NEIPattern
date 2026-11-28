package com.yg.neipattern.platform.gt.upload;

import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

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
 * Item inputs come from the cached page itself, so the selector circuit and any special slot the page draws are kept
 * exactly as the player sees them. Fluids are not part of that cache, so they come from the recipe behind the page.
 * Only guaranteed outputs are written: a by-product would make the pattern wait for something that may never appear.
 * </p>
 */
public final class GtEncodeRecipe {

    private GtEncodeRecipe() {}

    public static boolean isSupported(IRecipeHandler handler) {
        return handler instanceof GTNEIDefaultHandler;
    }

    public static EncodeRecipe read(IRecipeHandler handler, int recipeIndex) {
        if (!(handler instanceof GTNEIDefaultHandler)) return null;
        GTNEIDefaultHandler gt = (GTNEIDefaultHandler) handler;
        List<GTNEIDefaultHandler.CachedDefaultRecipe> cache = gt.getCache();
        if (cache == null || recipeIndex < 0 || recipeIndex >= cache.size()) return null;
        GTNEIDefaultHandler.CachedDefaultRecipe cached = cache.get(recipeIndex);
        if (cached == null || cached.mRecipe == null) return null;
        GTRecipe recipe = cached.mRecipe;

        EncodeRecipe draft = new EncodeRecipe();
        draft.crafting = false;
        if (cached.mInputs != null) for (PositionedStack positioned : cached.mInputs) {
            if (draft.inputs.size() >= EncodeRecipe.MAX_INPUTS) break;
            DraftStack stack = itemOf(positioned);
            if (!stack.isEmpty()) draft.inputs.add(stack);
        }
        if (recipe.mFluidInputs != null) for (FluidStack fluid : recipe.mFluidInputs) {
            if (draft.inputs.size() >= EncodeRecipe.MAX_INPUTS) break;
            if (fluid == null || fluid.getFluid() == null || fluid.amount <= 0) continue;
            draft.inputs.add(DraftStack.ofFluid(fluid));
        }
        if (recipe.mOutputs != null) for (int index = 0; index < recipe.mOutputs.length; index++) {
            if (draft.outputs.size() >= EncodeRecipe.MAX_OUTPUTS) break;
            ItemStack output = recipe.mOutputs[index];
            if (output == null || output.getItem() == null || output.stackSize <= 0) continue;
            if (chance(recipe.mOutputChances, index) < 10000) continue;
            draft.outputs.add(DraftStack.ofItem(output));
        }
        if (recipe.mFluidOutputs != null) for (int index = 0; index < recipe.mFluidOutputs.length; index++) {
            if (draft.outputs.size() >= EncodeRecipe.MAX_OUTPUTS) break;
            FluidStack output = recipe.mFluidOutputs[index];
            if (output == null || output.getFluid() == null || output.amount <= 0) continue;
            if (chance(recipe.mFluidOutputChances, index) < 10000) continue;
            draft.outputs.add(DraftStack.ofFluid(output));
        }
        return draft.isEncodable() ? draft : null;
    }

    /** A missing chance array means the slot is guaranteed. */
    private static int chance(int[] chances, int index) {
        if (chances == null || index < 0 || index >= chances.length) return 10000;
        return chances[index];
    }

    private static DraftStack itemOf(PositionedStack positioned) {
        if (positioned == null) return DraftStack.empty();
        if (positioned.item != null && positioned.item.getItem() != null) return DraftStack.ofItem(positioned.item);
        if (positioned.items != null) for (ItemStack candidate : positioned.items)
            if (candidate != null && candidate.getItem() != null) return DraftStack.ofItem(candidate);
        return DraftStack.empty();
    }
}
