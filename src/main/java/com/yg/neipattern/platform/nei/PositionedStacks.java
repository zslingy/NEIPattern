package com.yg.neipattern.platform.nei;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;

import com.yg.neipattern.recipe.DraftStack;
import com.yg.neipattern.recipe.PatternSignature;

import codechicken.nei.PositionedStack;
import codechicken.nei.item.ItemFluidDisplay;
import codechicken.nei.recipe.StackInfo;

/**
 * Reads one NEI page slot as pattern contents.
 *
 * <p>
 * A slot is not always an item. NEI and the mods drawing fluids on their own pages put a fluid display in the same slot
 * list as the real ingredients - GregTech does this for every fluid input, including the fluid slots that overflow the
 * window - so a slot has to be read as what it draws: a fluid becomes the fluid it shows, with the amount the display
 * carries, and everything else stays an item.
 * </p>
 */
public final class PositionedStacks {

    /** Wire and memory cap for one slot's alternatives; NEI pages never come close. */
    public static final int MAX_CANDIDATES = 16;

    private PositionedStacks() {}

    /** The stack the page is showing, or the first alternative when it has not picked one yet. */
    public static ItemStack shown(PositionedStack positioned) {
        if (positioned == null) return null;
        ItemStack shown = positioned.item;
        if (shown != null && shown.getItem() != null) return shown;
        if (positioned.items != null) for (ItemStack candidate : positioned.items)
            if (candidate != null && candidate.getItem() != null) return candidate;
        return null;
    }

    /** The packet's own stack count, which is all a page that draws every stack as one can report. */
    public static int amount(PositionedStack positioned) {
        ItemStack shown = shown(positioned);
        return shown == null ? 0 : Math.max(1, shown.stackSize);
    }

    /**
     * A slot as pattern contents: a fluid display becomes the fluid it draws, anything else becomes an item with the
     * amount the caller asks for.
     */
    public static DraftStack draftOf(PositionedStack positioned, int amount) {
        ItemStack shown = shown(positioned);
        if (shown == null) return DraftStack.empty();
        return draftOf(shown, amount);
    }

    /** One concrete stack of a slot as pattern contents, with the amount the slot carries. */
    public static DraftStack draftOf(ItemStack stack, int amount) {
        if (stack == null || stack.getItem() == null) return DraftStack.empty();
        FluidStack fluid = fluidOf(stack);
        if (fluid != null) return DraftStack.ofFluid(fluid);
        ItemStack copy = stack.copy();
        copy.stackSize = Math.max(1, amount);
        return DraftStack.ofItem(copy);
    }

    /**
     * Every alternative NEI cycles through for one slot.
     *
     * <p>
     * A slot with several candidates is the page's way of saying "any of these"; NEI shows one at a time. Reading them
     * all is what lets the buttons ask "does the network hold this recipe with <em>some</em> representative" and lets
     * the server prefer one the network can actually make.
     * </p>
     */
    public static List<DraftStack> candidatesOf(PositionedStack positioned) {
        List<DraftStack> candidates = new ArrayList<>();
        if (positioned == null) return candidates;
        int amount = amount(positioned);
        Set<String> seen = new HashSet<>();
        ItemStack[] items = positioned.items;
        if (items != null) for (ItemStack candidate : items) {
            DraftStack draft = draftOf(candidate, amount);
            if (draft.isEmpty() || candidates.size() >= MAX_CANDIDATES) continue;
            if (seen.add(identity(draft))) candidates.add(draft);
        }
        if (candidates.isEmpty()) {
            DraftStack draft = draftOf(positioned, amount);
            if (!draft.isEmpty()) candidates.add(draft);
        }
        return candidates;
    }

    /** The index of the stack this slot is currently showing among {@link #candidatesOf}, or 0. */
    public static int shownIndex(PositionedStack positioned, List<DraftStack> candidates) {
        if (candidates == null || candidates.isEmpty()) return 0;
        String shown = identity(draftOf(positioned, amount(positioned)));
        for (int index = 0; index < candidates.size(); index++) {
            if (identity(candidates.get(index)).equals(shown)) return index;
        }
        return 0;
    }

    private static String identity(DraftStack draft) {
        if (draft == null || draft.isEmpty()) return "";
        if (draft.kind == DraftStack.FLUID) {
            String name = FluidRegistry.getFluidName(draft.fluid);
            return "f:" + name;
        }
        return "i:" + PatternSignature.itemToken(draft.item);
    }

    /**
     * The fluid a slot draws, or null when the slot holds a real item.
     *
     * <p>
     * A filled bucket or a fluid cell is a real item ingredient and must stay one, so the question is asked the way NEI
     * itself answers it: a display item is whatever the registered stringify handlers call one. The two known display
     * items are checked as well, which keeps the answer working if that lookup ever changes.
     * </p>
     */
    public static FluidStack fluidOf(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return null;
        FluidStack registered = registeredFluid(stack);
        if (registered != null) return registered;
        return knownDisplayFluid(stack);
    }

    private static FluidStack registeredFluid(ItemStack stack) {
        try {
            if (!StackInfo.isFluidDisplayItem(stack)) return null;
            FluidStack fluid = StackInfo.getFluid(stack);
            return usable(fluid) ? fluid : null;
        } catch (RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    /** NEI's own fluid display and the one Neo ECO draws with; only those two are unpacked. */
    private static FluidStack knownDisplayFluid(ItemStack stack) {
        Item item = stack.getItem();
        if (!(item instanceof IFluidContainerItem)) return null;
        boolean display = item == ItemFluidDisplay.INSTANCE
            || "cn.dancingsnow.neoecoae.platform.minecraft.FluidDisplayItem".equals(
                item.getClass()
                    .getName());
        if (!display) return null;
        try {
            FluidStack fluid = ((IFluidContainerItem) item).getFluid(stack);
            return usable(fluid) ? fluid : null;
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private static boolean usable(FluidStack fluid) {
        return fluid != null && fluid.getFluid() != null && fluid.amount > 0;
    }
}
