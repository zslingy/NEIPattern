package com.yg.neipattern.platform.nei.encode;

import java.util.List;

import net.minecraft.item.ItemStack;

import com.yg.neipattern.NEIPattern;
import com.yg.neipattern.recipe.DraftStack;
import com.yg.neipattern.recipe.PageDescriptor;

import codechicken.nei.guihook.GuiContainerManager;

/**
 * Draws the alternative the network can make into the ingredient slots of a recipe page.
 *
 * <p>
 * NEI rotates a slot's alternatives on its own timer, so a page can be showing an item the network cannot produce while
 * a neighbour in the same group is one it can. The server picks that neighbour - the same pick a click encodes with -
 * and this paints it over the slot, which is what makes the switch visible: what the page shows is what will be
 * written.
 * </p>
 *
 * <p>
 * Only the icon and its count are painted, and only for item alternatives: a fluid is left as NEI draws it, because a
 * fluid display and an item icon do not share a renderer. Nothing is painted outside the page, for the same reason the
 * highlight stops at the page edge - a slot's coordinates are page-relative but its width is a reservation, not a size.
 * </p>
 */
public final class PreferredStacks {

    private static final int SLOT_SIZE = 16;

    /** One broken icon is explained once; repeats stay silent so a bad frame cannot flood the log. */
    private static boolean reported;

    private PreferredStacks() {}

    /**
     * @param preferred one entry per ingredient slot, inputs only, as the server answered for this page
     */
    public static void draw(int originX, int originY, PageDescriptor page, byte[] preferred, int pageWidth,
        int pageHeight) {
        if (page == null || preferred == null || preferred.length == 0) return;
        List<PageDescriptor.Slot> slots = page.inputs;
        int count = Math.min(preferred.length, slots.size());
        for (int index = 0; index < count; index++) {
            PageDescriptor.Slot slot = slots.get(index);
            int chosen = preferred[index];
            if (chosen < 0 || chosen >= slot.candidates.size()) continue;
            // The page is already drawing this one; painting it again would only cost a frame.
            if (chosen == slot.shownIndex) continue;
            if (!onPage(slot, pageWidth, pageHeight)) continue;
            ItemStack icon = iconOf(slot.candidates.get(chosen));
            if (icon == null) continue;
            try {
                GuiContainerManager.drawItem(originX + slot.relx, originY + slot.rely, icon, true, "");
            } catch (RuntimeException | LinkageError unrenderable) {
                // One item with a broken renderer must not stop NEI from drawing its own recipe page.
                if (reported) continue;
                reported = true;
                NEIPattern.LOG.warn("NEI recipe page: a chosen alternative could not be drawn", unrenderable);
            }
        }
    }

    private static ItemStack iconOf(DraftStack stack) {
        if (stack == null || stack.isEmpty() || stack.kind != DraftStack.ITEM) return null;
        return stack.toItemStack();
    }

    private static boolean onPage(PageDescriptor.Slot slot, int pageWidth, int pageHeight) {
        if (!slot.placed) return false;
        if (slot.relx < 0 || slot.rely < 0) return false;
        if (pageWidth > 0 && slot.relx + SLOT_SIZE > pageWidth) return false;
        if (pageHeight > 0 && slot.rely + SLOT_SIZE > pageHeight) return false;
        return true;
    }
}
