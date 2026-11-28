package com.yg.neipattern.platform.nei.encode;

import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.inventory.GuiContainer;

import org.lwjgl.opengl.GL11;

import com.yg.neipattern.Config;
import com.yg.neipattern.NEIPattern;

import codechicken.nei.guihook.GuiContainerManager;

/**
 * Draws the pattern a NEI page would encode into, next to the encode button.
 *
 * <p>
 * The panel copies what AE2's pattern encoding terminal shows: an input grid, an arrow and the outputs, each cell an
 * item or fluid icon with the amount the pattern stores. It is drawn by {@link #draw(GuiContainer)} from the tail of
 * NEI's tooltip pass, which is the last paint of a container frame, so the recipe underneath never covers it.
 * </p>
 *
 * <p>
 * Inputs and outputs are laid out in rows of at most nine: three columns for the small pages NEI usually shows, and a
 * squarer grid once a GregTech page carries more. Nothing is folded away, because the panel is supposed to answer
 * "what exactly ends up in the pattern".
 * </p>
 */
public final class EncodePreviewPanel {

    private static final int SLOT = 18;
    private static final int PADDING = 4;
    /** Room between the input grid and the output grid, arrow included. */
    private static final int ARROW = 18;
    private static final int MAX_COLUMNS = 9;
    private static final int CELL_INSET = 1;

    private static final int BORDER_COLOUR = 0xFF3A3A3A;
    private static final int BACKGROUND_COLOUR = 0xF0101010;
    private static final int SLOT_COLOUR = 0xFF161616;
    private static final int SLOT_EDGE_COLOUR = 0xFF343434;
    private static final int ARROW_COLOUR = 0xFFAAAAAA;

    private static boolean reportedFailure;

    private EncodePreviewPanel() {}

    /** Called after NEI has drawn its own tooltip, so anything painted here sits on top of the whole recipe page. */
    public static void draw(GuiContainer window, int mouseX, int mouseY) {
        if (!Config.neiEncodePreview || window == null) return;
        NeiEncodeButtons.Hover hover = NeiEncodeButtons.hovered();
        if (hover == null || hover.gui != window) return;
        EncodePreview preview = EncodePreview.of(hover.gui, hover.index);
        if (preview == null || preview.inputs.isEmpty() && preview.outputs.isEmpty()) return;
        try {
            render(window, preview, hover.screenX(mouseX), hover.screenY(mouseY));
        } catch (RuntimeException | LinkageError broken) {
            // A single unrenderable icon must not take NEI's recipe screen down with it.
            if (!reportedFailure) {
                reportedFailure = true;
                NEIPattern.LOG.warn("NEI encode preview could not be drawn", broken);
            }
        }
    }

    private static void render(GuiContainer window, EncodePreview preview, int buttonX, int buttonY) {
        int inputColumns = columns(preview.inputs.size(), preview.crafting);
        int outputColumns = outputColumns(preview.outputs.size());
        int height = Math.max(rows(preview.inputs.size(), inputColumns), rows(preview.outputs.size(), outputColumns));
        int width = PADDING * 2 + inputColumns * SLOT + ARROW + outputColumns * SLOT;
        int panelHeight = PADDING * 2 + height * SLOT;
        int left = left(window, width, buttonX);
        int top = top(window, panelHeight, buttonY);

        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        Gui.drawRect(left - 1, top - 1, left + width + 1, top + panelHeight + 1, BORDER_COLOUR);
        Gui.drawRect(left, top, left + width, top + panelHeight, BACKGROUND_COLOUR);

        int inputLeft = left + PADDING;
        int inputTop = top + PADDING;
        int outputLeft = inputLeft + inputColumns * SLOT + ARROW;
        drawCells(preview.inputs, inputColumns, inputLeft, inputTop);
        drawCells(preview.outputs, outputColumns, outputLeft, inputTop);
        drawArrow(inputLeft + inputColumns * SLOT + (ARROW - 14) / 2, inputTop + height * SLOT / 2 - 4, ARROW_COLOUR);

        drawIcons(preview.inputs, inputColumns, inputLeft, inputTop);
        drawIcons(preview.outputs, outputColumns, outputLeft, inputTop);

        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_LIGHTING);
    }

    /** Left of the button by default, right of it when the left edge would fall off the screen. */
    private static int left(GuiContainer window, int width, int buttonX) {
        int left = buttonX - width - 2;
        if (left < 2) left = buttonX + NeiEncodeButtons.SIZE + 2;
        int limit = window.width - width - 2;
        if (left > limit) left = limit;
        return Math.max(2, left);
    }

    private static int top(GuiContainer window, int height, int buttonY) {
        int limit = window.height - height - 2;
        int top = Math.min(buttonY, limit);
        return Math.max(2, top);
    }

    /** Three columns for a small page, a squarer grid once a GregTech page carries more than nine ingredients. */
    static int columns(int count, boolean crafting) {
        if (count <= 0) return 0;
        if (crafting) return 3;
        if (count <= 9) return Math.max(1, Math.min(3, count));
        return Math.min(MAX_COLUMNS, (int) Math.ceil(Math.sqrt(count)));
    }

    /** Outputs stay a single column up to three, which is how AE2's own grid reads. */
    static int outputColumns(int count) {
        if (count <= 0) return 0;
        if (count <= 3) return 1;
        return Math.min(MAX_COLUMNS, (int) Math.ceil(Math.sqrt(count)));
    }

    static int rows(int count, int columns) {
        return columns <= 0 ? 0 : (count + columns - 1) / columns;
    }

    private static void drawCells(List<EncodePreview.Slot> slots, int columns, int left, int top) {
        for (int index = 0; index < slots.size(); index++) {
            int x = left + index % columns * SLOT;
            int y = top + index / columns * SLOT;
            Gui.drawRect(x, y, x + SLOT, y + SLOT, SLOT_EDGE_COLOUR);
            Gui.drawRect(x + CELL_INSET, y + CELL_INSET, x + SLOT - CELL_INSET, y + SLOT - CELL_INSET, SLOT_COLOUR);
        }
    }

    private static void drawIcons(List<EncodePreview.Slot> slots, int columns, int left, int top) {
        for (int index = 0; index < slots.size(); index++) {
            EncodePreview.Slot slot = slots.get(index);
            if (slot.isEmpty()) continue;
            int x = left + index % columns * SLOT + CELL_INSET;
            int y = top + index / columns * SLOT + CELL_INSET;
            GuiContainerManager.drawItem(x, y, slot.icon, true, label(slot));
        }
    }

    /** The amount the pattern stores: plain digits up to a thousand, then the short form AE2 itself uses. */
    static String label(EncodePreview.Slot slot) {
        if (slot.amount <= 1L && !slot.fluid) return "";
        long amount = slot.amount;
        if (amount < 1000L) return Long.toString(amount);
        if (amount < 10_000L)
            return amount % 1000L == 0L ? amount / 1000L + "k" : String.format(Locale.ROOT, "%.1fk", amount / 1000.0D);
        if (amount < 1_000_000L) return amount / 1000L + "k";
        return String.format(Locale.ROOT, "%.1fM", amount / 1_000_000.0D);
    }

    /** A short shaft with a stepped head: four rects read as an arrow without touching the tessellator mode. */
    private static void drawArrow(int left, int top, int colour) {
        int middle = top + 4;
        Gui.drawRect(left, middle - 1, left + 6, middle + 1, colour);
        for (int step = 0; step < 4; step++) {
            int half = 2 * (4 - step) - 1;
            int x = left + 6 + step * 2;
            Gui.drawRect(x, middle - half / 2, x + 2, middle - half / 2 + half, colour);
        }
    }
}
