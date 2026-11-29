package com.yg.neipattern.platform.nei.encode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.yg.neipattern.recipe.DraftStack;
import com.yg.neipattern.recipe.EncodeRecipe;

import codechicken.nei.item.ItemFluidDisplay;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.IRecipeHandler;

/**
 * The pattern one NEI page would encode into, resolved into slots that can be drawn.
 *
 * <p>
 * The contents are read from the page by the same {@link NeiRecipeReader} the click uses, so the preview is the pattern
 * itself rather than an approximation of it: a crafting pattern keeps its full 3x3 grid, a processing pattern keeps the
 * empty tail trimmed the way the encoder trims it, and fluids are shown as the fluid they are.
 * </p>
 *
 * <p>
 * Nothing is sent to the server. The page already holds everything the encoder writes, so hovering costs one page read
 * per {@link #LIFETIME_MILLIS} and nothing else.
 * </p>
 */
public final class EncodePreview {

    /** AE2 crafting patterns always carry a 3x3 grid, empty cells included. */
    private static final int CRAFTING_GRID = 9;
    /** NEI cycles alternatives about once per second, so the preview follows on the same rhythm. */
    private static final long LIFETIME_MILLIS = 500L;

    private static IRecipeHandler handler;
    private static int page = -1, type = -1;
    private static long builtAt;
    private static final Map<Long, EncodePreview> PREVIEWS = new HashMap<>();

    public final boolean crafting;
    public final List<Slot> inputs;
    public final List<Slot> outputs;
    /** True when reading for a circuit variant actually replaced or added an input, so this preview differs. */
    public final boolean converted;

    private EncodePreview(EncodeRecipe draft) {
        this.crafting = draft.crafting;
        this.converted = draft.converted;
        int inputCount = crafting ? CRAFTING_GRID : trimmed(draft.inputs);
        int outputCount = crafting ? Math.min(1, draft.outputs.size()) : Math.max(1, trimmed(draft.outputs));
        this.inputs = slots(draft.inputs, inputCount);
        this.outputs = slots(draft.outputs, Math.min(outputCount, draft.outputs.size()));
    }

    /** One drawn cell: an item icon, or the fluid display NEI itself uses, plus the amount the pattern stores. */
    public static final class Slot {

        public static final Slot EMPTY = new Slot(null, 0L, false);

        public final ItemStack icon;
        public final long amount;
        public final boolean fluid;

        private Slot(ItemStack icon, long amount, boolean fluid) {
            this.icon = icon;
            this.amount = amount;
            this.fluid = fluid;
        }

        public boolean isEmpty() {
            return icon == null;
        }
    }

    /**
     * Null when the page cannot be encoded, which is also when the button does nothing.
     *
     * <p>
     * Both variants of one page are kept at once: the button asks for the plain page while the pointer is only hovering
     * and for the circuit page while Ctrl is held, and the hint below the panel needs to know whether the circuit
     * variant would change anything at all. One page read per variant per {@link #LIFETIME_MILLIS} is the cost of that.
     * </p>
     */
    public static EncodePreview of(GuiRecipe<?> gui, int recipeIndex, EncodeRecipe.Variant variant) {
        if (gui == null) return null;
        IRecipeHandler current = gui.getHandler();
        if (current == null) return null;
        long now = System.currentTimeMillis();
        if (current != handler || gui.page != page || gui.recipetype != type || now - builtAt > LIFETIME_MILLIS) {
            handler = current;
            page = gui.page;
            type = gui.recipetype;
            builtAt = now;
            PREVIEWS.clear();
        }
        EncodeRecipe.Variant mode = variant == null ? EncodeRecipe.Variant.PLAIN : variant;
        Long key = key(mode, recipeIndex);
        if (PREVIEWS.containsKey(key)) return PREVIEWS.get(key);
        EncodePreview preview = compute(current, recipeIndex, mode);
        PREVIEWS.put(key, preview);
        return preview;
    }

    private static long key(EncodeRecipe.Variant variant, int recipeIndex) {
        return ((long) variant.ordinal() << 32) | (recipeIndex & 0xFFFFFFFFL);
    }

    private static EncodePreview compute(IRecipeHandler handler, int recipeIndex, EncodeRecipe.Variant variant) {
        EncodeRecipe draft;
        try {
            draft = NeiRecipeReader.read(handler, recipeIndex, variant);
            if (draft == null || !draft.isEncodable()) return null;
            return new EncodePreview(draft);
        } catch (RuntimeException | LinkageError unreadable) {
            return null;
        }
    }

    /** Same rule as the encoder: AE2 keeps the slots it is given, so a trailing empty tail is dropped, holes stay. */
    private static int trimmed(List<DraftStack> stacks) {
        int last = stacks.size();
        while (last > 0 && stacks.get(last - 1)
            .isEmpty()) last--;
        return last;
    }

    private static List<Slot> slots(List<DraftStack> source, int count) {
        if (count <= 0) return new ArrayList<>();
        List<Slot> slots = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            slots.add(index < source.size() ? slotOf(source.get(index)) : Slot.EMPTY);
        }
        return slots;
    }

    private static Slot slotOf(DraftStack stack) {
        if (stack == null || stack.isEmpty()) return Slot.EMPTY;
        if (stack.kind == DraftStack.FLUID) {
            FluidStack fluid = stack.toFluidStack();
            if (fluid == null) return Slot.EMPTY;
            try {
                ItemStack icon = ItemFluidDisplay.createStack(fluid);
                return icon == null ? Slot.EMPTY : new Slot(icon, stack.amount, true);
            } catch (RuntimeException | LinkageError unavailable) {
                return Slot.EMPTY;
            }
        }
        ItemStack icon = stack.toItemStack();
        return icon == null ? Slot.EMPTY : new Slot(icon, stack.amount, false);
    }
}
