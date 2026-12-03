package com.yg.neipattern.platform.nei.encode;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import com.yg.neipattern.Config;
import com.yg.neipattern.NEIPattern;
import com.yg.neipattern.recipe.EncodeRecipe;
import com.yg.neipattern.recipe.PageDescriptor;

import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.recipe.GuiRecipe;

/**
 * Draws the pattern a NEI page would encode into, next to the mouse pointer.
 *
 * <p>
 * The panel copies what AE2's pattern encoding terminal shows: an input grid, an arrow and the outputs, each cell an
 * item or fluid icon with the amount the pattern stores. Below it sit the button's own lines, so the whole thing is one
 * box that follows the pointer the way NEI's tooltip does.
 * </p>
 *
 * <p>
 * It is painted from {@link #objectsPass(GuiContainer, int, int)}, the tail of NEI's own draw pass, which runs after
 * the
 * recipe ingredients; nothing on the page can cover it. NEI's tooltip pass is deliberately not used: in a large pack
 * its
 * patch to the container's tooltip call does not always land, and a preview that only appears on some screens is worse
 * than one drawn a layer lower.
 * </p>
 */
public final class EncodePreviewPanel {

    private static final int SLOT = 18;
    private static final int PADDING = 4;
    /** Room between the input grid and the output grid, arrow included. */
    private static final int ARROW = 18;
    private static final int MAX_COLUMNS = 9;
    private static final int CELL_INSET = 1;
    private static final int LINE_HEIGHT = 10;
    /** NEI places its own tooltip at the pointer with this offset; the panel sits in the same place. */
    private static final int MOUSE_OFFSET_X = 12;
    private static final int MOUSE_OFFSET_Y = -12;

    private static final int BORDER_COLOUR = 0xFF3A3A3A;
    private static final int BACKGROUND_COLOUR = 0xF0101010;
    private static final int SLOT_COLOUR = 0xFF161616;
    private static final int SLOT_EDGE_COLOUR = 0xFF343434;
    private static final int ARROW_COLOUR = 0xFFAAAAAA;

    private static boolean reportedFailure;
    /** Reused for reading the model-view matrix, so a frame does not allocate. */
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
    /** States already explained in the log once; repeats stay at debug level. */
    private static final Set<String> REPORTED = new HashSet<>();
    private static long lastNoteAt;
    private static String lastNote = "";

    private EncodePreviewPanel() {}

    /**
     * Main entry point: the tail of the pass NEI uses to draw recipe ingredients.
     *
     * <p>
     * It runs after the page's foreground layer and after NEI's own item drawing, in untranslated screen space, so the
     * box lands above the recipe.
     * </p>
     */
    public static void objectsPass(GuiContainer window, int mouseX, int mouseY) {
        if (!(window instanceof GuiRecipe)) {
            note("NEI draw pass reached, but this is not a recipe screen");
            return;
        }
        if (!Config.neiEncodePreview) {
            note("preview disabled in the config");
            return;
        }
        NeiEncodeButtons.Hover hover = NeiEncodeButtons.hovered();
        if (hover == null) {
            note("no encode button under the mouse");
            return;
        }
        try {
            PageDescriptor page = PageDescriptors.of(hover.gui, hover.index, hover.variant);
            // The alternatives the page is showing instead of NEI's cycling: a click encodes those, so the preview must
            // not show the ones the page had before the switch was answered.
            byte[] preferred = page == null ? null : NeiEncodeClient.preferred(page.key);
            EncodePreview preview = EncodePreview.of(hover.gui, hover.index, hover.variant, preferred);
            if (preview == null) {
                note("page could not be read as a pattern");
                return;
            }
            if (preview.inputs.isEmpty() && preview.outputs.isEmpty()) {
                note("pattern is empty");
                return;
            }
            note("preview drawn");
            boolean present = page != null && NeiEncodeClient.present(page.key);
            render(window, preview, mouseX, mouseY, present, textLines(present, hover));
        } catch (RuntimeException | LinkageError broken) {
            // A single unrenderable icon must not take NEI's recipe screen down with it.
            if (!reportedFailure) {
                reportedFailure = true;
                NEIPattern.LOG.warn("NEI encode preview could not be drawn", broken);
            }
        }
    }

    /**
     * Each distinct state is explained once at info level, so a log always says which decision stopped the preview;
     * repeats stay at debug level, at most one line every two seconds.
     */
    private static void note(String state) {
        long now = System.currentTimeMillis();
        if (REPORTED.add(state)) {
            NEIPattern.LOG.info("NEI encode preview: {}", state);
            lastNote = state;
            lastNoteAt = now;
            return;
        }
        if (state.equals(lastNote) && now - lastNoteAt < 2000L) return;
        lastNote = state;
        lastNoteAt = now;
        NEIPattern.LOG.debug("NEI encode preview: {}", state);
    }

    private static void render(GuiContainer window, EncodePreview preview, int mouseX, int mouseY, boolean present,
        List<String> lines) {
        int inputColumns = columns(preview.inputs.size(), preview.crafting);
        int outputColumns = outputColumns(preview.outputs.size());
        int gridHeight = Math
            .max(rows(preview.inputs.size(), inputColumns), rows(preview.outputs.size(), outputColumns));
        int gridWidth = inputColumns * SLOT + ARROW + outputColumns * SLOT;
        int panelWidth = PADDING * 2 + gridWidth;
        int panelHeight = PADDING * 2 + gridHeight * SLOT;

        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        int textWidth = 0;
        if (font != null) for (String line : lines) textWidth = Math.max(textWidth, font.getStringWidth(line));
        int textHeight = lines.size() * LINE_HEIGHT + 4;
        int boxWidth = Math.max(panelWidth, textWidth + 4);
        int boxHeight = panelHeight + 2 + textHeight;

        int left = clampX(window, mouseX + MOUSE_OFFSET_X, boxWidth);
        int top = clampY(window, mouseY + MOUSE_OFFSET_Y, boxHeight);

        // NEI injects its draw pass inside GuiContainer's own push/translate, so the matrix here is shifted by the
        // GUI origin while the mouse arrives in screen coordinates. Undo that shift and paint in screen space.
        float shiftX = 0.0F, shiftY = 0.0F;
        MATRIX.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MATRIX);
        shiftX = MATRIX.get(12);
        shiftY = MATRIX.get(13);
        GL11.glPushMatrix();
        GL11.glTranslatef(-shiftX, -shiftY, 0.0F);

        // NEI scissor-clips its scrolling recipe widgets; a leftover scissor would clip this box away entirely.
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        Gui.drawRect(left - 1, top - 1, left + panelWidth + 1, top + panelHeight + 1, BORDER_COLOUR);
        Gui.drawRect(left, top, left + panelWidth, top + panelHeight, BACKGROUND_COLOUR);

        int inputLeft = left + PADDING;
        int inputTop = top + PADDING;
        int outputLeft = inputLeft + inputColumns * SLOT + ARROW;
        drawCells(preview.inputs, inputColumns, inputLeft, inputTop);
        drawCells(preview.outputs, outputColumns, outputLeft, inputTop);
        drawArrow(
            inputLeft + inputColumns * SLOT + (ARROW - 14) / 2,
            inputTop + gridHeight * SLOT / 2 - 4,
            ARROW_COLOUR);

        drawIcons(preview.inputs, inputColumns, inputLeft, inputTop);
        drawIcons(preview.outputs, outputColumns, outputLeft, inputTop);
        drawLines(font, left, top + panelHeight + 2, Math.max(panelWidth, textWidth + 4), textHeight, lines);

        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glPopMatrix();
        noteShift(shiftX, shiftY, mouseX, mouseY, left, top);
    }

    /** Logged once: the GUI's translation decides whether the box can be placed from the raw mouse position. */
    private static void noteShift(float shiftX, float shiftY, int mouseX, int mouseY, int left, int top) {
        if (!REPORTED.add("drawn at gui shift")) return;
        NEIPattern.LOG.info(
            "NEI encode preview: drawn at {},{} with the GUI shifted by {},{} and the mouse at {},{}",
            left,
            top,
            shiftX,
            shiftY,
            mouseX,
            mouseY);
    }

    /**
     * The button's own explanation: what a click does, what shift does, what Ctrl offers, and whether the network
     * already has it.
     *
     * <p>
     * The Ctrl line only appears on a page it would actually change: a GregTech page whose recipe keeps an input, or
     * one
     * the toolkit's reset mode would add an empty circuit to. Everywhere else the gesture would write the very pattern
     * already shown, and a hint about it would only add noise.
     * </p>
     */
    private static List<String> textLines(boolean present, NeiEncodeButtons.Hover hover) {
        List<String> lines = new ArrayList<>(4);
        lines.add(EnumChatFormatting.AQUA + translate("nei.neipattern.encode.tooltip"));
        lines.add(EnumChatFormatting.GRAY + translate("nei.neipattern.encode.tooltip.shift"));
        String hint = circuitHint(hover);
        if (hint != null) lines.add(hint);
        if (present) lines.add(EnumChatFormatting.GREEN + translate("nei.neipattern.encode.tooltip.present"));
        return lines;
    }

    /**
     * The Ctrl line for this page, or null when the gesture would write the same pattern anyway.
     *
     * <p>
     * One wording whether Ctrl is held or not: the gesture now does one thing only - write the page with programming
     * circuits, adding an empty one when there is nothing to convert - so a second line about what is currently held
     * would only repeat the first.
     * </p>
     */
    private static String circuitHint(NeiEncodeButtons.Hover hover) {
        if (hover == null) return null;
        EncodeRecipe.Variant wanted = NeiEncodeButtons.circuitsVariant();
        if (wanted == EncodeRecipe.Variant.PLAIN) return null;
        EncodePreview circuits = EncodePreview.of(hover.gui, hover.index, wanted, null);
        if (circuits == null || !circuits.converted) return null;
        boolean active = hover.variant != EncodeRecipe.Variant.PLAIN;
        return (active ? EnumChatFormatting.AQUA : EnumChatFormatting.GRAY)
            + translate("nei.neipattern.encode.tooltip.ctrl");
    }

    private static void drawLines(FontRenderer font, int left, int top, int width, int height, List<String> lines) {
        if (font == null) return;
        Gui.drawRect(left - 1, top - 1, left + width + 1, top + height + 1, BORDER_COLOUR);
        Gui.drawRect(left, top, left + width, top + height, BACKGROUND_COLOUR);
        for (int index = 0; index < lines.size(); index++) {
            font.drawStringWithShadow(lines.get(index), left + 2, top + 2 + index * LINE_HEIGHT, 0xFFFFFF);
        }
    }

    /** Keeps the box on screen even when the pointer is near an edge, the way a tooltip behaves. */
    private static int clampX(GuiContainer window, int left, int width) {
        int limit = window.width - width - 2;
        if (left > limit) left = limit;
        return Math.max(2, left);
    }

    private static int clampY(GuiContainer window, int top, int height) {
        int limit = window.height - height - 2;
        if (top > limit) top = limit;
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

    /**
     * The amount the pattern stores, for the cells NEI does not label by itself.
     *
     * <p>
     * A fluid icon already carries its own amount: NEI's fluid display draws it in the corner of the icon, unit
     * included
     * ({@code codechicken.nei.item.FluidDisplayRenderer}). Labelling it here as well would print the same number twice,
     * once in each corner of the cell, so fluids are left to that renderer.
     * </p>
     */
    static String label(EncodePreview.Slot slot) {
        if (slot.fluid) return "";
        if (slot.amount <= 1L) return "";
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

    private static String translate(String key) {
        return StatCollector.translateToLocal(key);
    }
}
