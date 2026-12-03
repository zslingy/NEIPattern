package com.yg.neipattern.platform.nei.encode;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.yg.neipattern.recipe.PageDescriptor;

/**
 * The blue wash under the ingredient slots of the page the player is looking at.
 *
 * <p>
 * It is drawn on the recipe page itself, not in the encode preview, so a glance at a page says which ingredients the
 * network can already make. A slot with several alternatives is washed when <em>any</em> of them can be made: NEI
 * cycles
 * one at a time, and a highlight that blinked with the cycle would be unreadable.
 * </p>
 *
 * <p>
 * Every wash is exactly one item cell and must fall inside the page. A slot's own width and height describe how much
 * room a handler reserved for it, which is not a slot count - using them painted rectangles the size of the panel.
 * </p>
 */
public final class SlotHighlights {

    /** Translucent AE2 blue; strong enough to read on NEI's beige page, weak enough to leave the icon visible. */
    private static final int COLOUR = 0x5A3A78E0;
    private static final int SLOT_SIZE = 16;

    private SlotHighlights() {}

    /** @param mask one bit per slot, inputs first then outputs, as the server answered for this page */
    public static void draw(int originX, int originY, PageDescriptor page, long[] mask, int pageWidth, int pageHeight) {
        if (page == null || mask == null || mask.length == 0) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(
            ((COLOUR >> 16) & 0xFF) / 255.0F,
            ((COLOUR >> 8) & 0xFF) / 255.0F,
            (COLOUR & 0xFF) / 255.0F,
            ((COLOUR >>> 24) & 0xFF) / 255.0F);
        int bit = 0;
        for (PageDescriptor.Slot slot : page.inputs) {
            if (set(mask, bit++)) wash(originX, originY, slot, pageWidth, pageHeight);
        }
        for (PageDescriptor.Slot slot : page.outputs) {
            if (set(mask, bit++)) wash(originX, originY, slot, pageWidth, pageHeight);
        }
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glPopAttrib();
    }

    private static boolean set(long[] mask, int bit) {
        int word = bit >>> 6;
        return word < mask.length && (mask[word] & (1L << (bit & 63))) != 0L;
    }

    /** One cell, and only when the slot actually sits on the page. */
    private static void wash(int originX, int originY, PageDescriptor.Slot slot, int pageWidth, int pageHeight) {
        if (!slot.placed) return;
        if (slot.relx < 0 || slot.rely < 0) return;
        if (pageWidth > 0 && slot.relx + SLOT_SIZE > pageWidth) return;
        if (pageHeight > 0 && slot.rely + SLOT_SIZE > pageHeight) return;
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        int x = originX + slot.relx, y = originY + slot.rely;
        tessellator.addVertex(x, y + SLOT_SIZE, 0);
        tessellator.addVertex(x + SLOT_SIZE, y + SLOT_SIZE, 0);
        tessellator.addVertex(x + SLOT_SIZE, y, 0);
        tessellator.addVertex(x, y, 0);
        tessellator.draw();
    }
}
