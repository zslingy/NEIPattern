package com.yg.neipattern.platform.nei.encode;

import java.awt.Point;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import com.yg.neipattern.Config;
import com.yg.neipattern.NEIPattern;

import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.HandlerInfo;
import codechicken.nei.recipe.IRecipeHandler;

/**
 * The row of switches along the bottom left of every NEI recipe panel.
 *
 * <p>
 * NEI's recipe panel is taller than the recipe page it holds: the page sits at the top and the rest of the panel is
 * empty. The row therefore hangs off the panel's own bottom edge, not the page's, which is also why it never covers an
 * ingredient. Positions are given in the panel's coordinate space, the space NEI's foreground pass already draws in.
 * </p>
 *
 * <p>
 * The first four switches are this mod's own preferences about how a page is read, coloured and animated; the last two
 * are the pattern terminal's own switches, so they follow the terminal the player has instead of remembering a separate
 * value.
 * </p>
 */
public final class EncodeOptionButtons {

    public static final int SIZE = 10, GAP = 2, MARGIN = 2;
    /** Distance from the panel's bottom edge to the row. */
    private static final int BOTTOM_MARGIN = 4;
    /** Buttons left to right; the ids are {@link EncodeSettings}' own. */
    private static final byte[] ORDER = { EncodeSettings.REFINE, EncodeSettings.CRAFTABLE_FIRST,
        EncodeSettings.HIGHLIGHT, EncodeSettings.SUBSTITUTION, EncodeSettings.BE_SUBSTITUTION,
        EncodeSettings.PAUSE_CYCLING };

    private static final ResourceLocation ICONS = new ResourceLocation("neipattern", "textures/gui/encode_options.png");

    private static final int BACKGROUND_ON = 0xFF2F6DB5;
    private static final int BACKGROUND_OFF = 0xFF8C8C8C;
    private static final int BORDER_ON = 0xFF1B4A80;
    private static final int BORDER_OFF = 0xFF5C5C5C;
    private static final int BORDER_HOVER = 0xFFFFFFFF;
    private static final int TOOLTIP_BACKGROUND = 0xF0100010;
    private static final int TOOLTIP_BORDER = 0xFF3A78E0;
    private static final int TOOLTIP_WIDTH = 150;
    /** Resolved reflective fields, by name; the values themselves are read on every call. */
    private static final Map<String, java.lang.reflect.Field> FIELDS = new HashMap<>();
    private static boolean reportedPanelHeight;

    private EncodeOptionButtons() {}

    /** Draws the row and, when the mouse is on one of them, its explanation. */
    public static void draw(GuiRecipe<?> gui, HandlerInfo info, int mouseX, int mouseY) {
        if (!Config.neiEncodeButton || gui == null || info == null) return;
        IRecipeHandler handler = gui.getHandler();
        if (handler == null) return;
        int index = firstReadablePage(gui, handler);
        if (index < 0) return;
        Point origin = gui.getRecipePosition(index);
        if (origin == null) return;
        boolean[] states = EncodeSettings.states();
        int x = rowX(origin.x);
        int y = rowY(gui, origin, info);
        // Everything here is in panel coordinates: the row is drawn in NEI's translated space, so the mouse has to be
        // moved into that same space by removing the panel's offset - and only that.
        int hoveredX = mouseX - guiLeft(gui), hoveredY = mouseY - guiTop(gui);
        drawRow(x, y, hoveredX, hoveredY, states);
        int hovered = hit(hoveredX, hoveredY, x, y);
        if (hovered >= 0) drawTooltip(x, y, hovered, states, origin, info);
    }

    /** Returns true when the click was this row's, so NEI never sees it. */
    public static boolean click(GuiRecipe<?> gui, HandlerInfo info, int mouseX, int mouseY) {
        if (!Config.neiEncodeButton || gui == null || info == null) return false;
        IRecipeHandler handler = gui.getHandler();
        if (handler == null) return false;
        int index = firstReadablePage(gui, handler);
        if (index < 0) return false;
        Point origin = gui.getRecipePosition(index);
        if (origin == null) return false;
        int panelMouseX = mouseX - guiLeft(gui), panelMouseY = mouseY - guiTop(gui);
        int x = rowX(origin.x), y = rowY(gui, origin, info);
        int hit = hit(panelMouseX, panelMouseY, x, y);
        if (hit < 0) {
            NEIPattern.LOG.debug(
                "neipattern option row: miss at mouse=({}, {}) panel=({}, {}) row=({}, {})",
                mouseX,
                mouseY,
                panelMouseX,
                panelMouseY,
                x,
                y);
            return false;
        }
        EncodeSettings.toggle(ORDER[hit]);
        Minecraft.getMinecraft()
            .getSoundHandler()
            .playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1.0F));
        return true;
    }

    /** Left edge of the row: the same left edge the recipe page itself starts at. */
    private static int rowX(int originX) {
        return originX + MARGIN;
    }

    /**
     * The row sits just above the recipe panel's own bottom edge.
     *
     * <p>
     * NEI's panel is much taller than the recipe page it holds - the page hangs at the panel's top and the rest is
     * empty
     * beige - so the page's own height is the wrong reference: it puts the row right under the ingredient grid. The
     * panel height is read off the container instead, with the page bottom as a fallback if that ever changes.
     * </p>
     */
    private static int rowY(GuiRecipe<?> gui, Point origin, HandlerInfo info) {
        int panel = panelHeight(gui);
        if (panel > SIZE + BOTTOM_MARGIN) return panel - SIZE - BOTTOM_MARGIN;
        return origin.y + Math.max(SIZE + MARGIN, info.getHeight() - SIZE - 3);
    }

    /**
     * {@code GuiContainer#guiLeft}: the panel's offset from the screen.
     *
     * <p>
     * The field is inherited and, without a refmap, a mixin shadow cannot resolve it, so it is read reflectively. The
     * {@code Field} is cached; the value is not, because a resize moves the panel.
     * </p>
     */
    private static int guiLeft(GuiRecipe<?> gui) {
        return intField(gui, "field_147003_i", "guiLeft");
    }

    private static int guiTop(GuiRecipe<?> gui) {
        return intField(gui, "field_147009_r", "guiTop");
    }

    /** {@code GuiContainer#ySize}: the NEI panel's own height, which is taller than the recipe page it holds. */
    private static int panelHeight(GuiRecipe<?> gui) {
        int height = intField(gui, "field_147000_g", "ySize");
        if (!reportedPanelHeight) {
            reportedPanelHeight = true;
            NEIPattern.LOG.info("NEI recipe panel is {} px tall; the option row hangs above its bottom edge.", height);
        }
        return height;
    }

    private static int intField(Object target, String srg, String mcp) {
        for (String name : new String[] { srg, mcp }) {
            java.lang.reflect.Field field = FIELDS.get(name);
            if (field == null) {
                field = find(target.getClass(), name);
                if (field == null) continue;
                FIELDS.put(name, field);
            }
            try {
                Object value = field.get(target);
                if (value instanceof Integer) return (Integer) value;
            } catch (RuntimeException | IllegalAccessException unreadable) {
                return 0;
            }
        }
        return 0;
    }

    private static java.lang.reflect.Field find(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                java.lang.reflect.Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException missing) {
                // Keep walking up; the field lives on GuiContainer.
            } catch (RuntimeException denied) {
                // A class that refuses reflection reads as "no field"; the caller falls back.
            }
        }
        return null;
    }

    /**
     * The page the row belongs to.
     *
     * <p>
     * NEI can lay out more than one recipe per page; the switches are global, so they are drawn once, on the first page
     * that actually drew itself. A page whose position has not been set is skipped because its origin would be (0, 0).
     * </p>
     */
    private static int firstReadablePage(GuiRecipe<?> gui, IRecipeHandler handler) {
        List<Integer> indices;
        try {
            indices = gui.getRecipeIndices();
        } catch (RuntimeException | LinkageError unreadable) {
            return -1;
        }
        if (indices == null) return -1;
        for (Integer index : indices) {
            if (index == null || !NeiRecipeReader.hasRecipe(handler, index)) continue;
            Point origin = gui.getRecipePosition(index);
            if (origin == null || origin.x == 0 && origin.y == 0) continue;
            return index;
        }
        return -1;
    }

    private static int hit(int mouseX, int mouseY, int x, int y) {
        if (mouseY < y || mouseY >= y + SIZE) return -1;
        for (int position = 0; position < ORDER.length; position++) {
            int left = x + position * (SIZE + GAP);
            if (mouseX >= left && mouseX < left + SIZE) return position;
        }
        return -1;
    }

    private static void drawRow(int x, int y, int mouseX, int mouseY, boolean[] states) {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(ICONS);
        for (int position = 0; position < ORDER.length; position++) {
            boolean on = position < states.length && states[position];
            boolean hovered = hit(mouseX, mouseY, x, y) == position;
            int left = x + position * (SIZE + GAP);
            fill(left, y, SIZE, SIZE, on ? BACKGROUND_ON : BACKGROUND_OFF);
            outline(left, y, SIZE, SIZE, hovered ? BORDER_HOVER : on ? BORDER_ON : BORDER_OFF);
            drawIcon(left, y, position, on);
        }
    }

    private static void drawIcon(int x, int y, int position, boolean on) {
        float shade = on ? 1.0F : 0.86F;
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(shade, shade, shade, 1.0F);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        float u0 = (float) position / ORDER.length, u1 = (float) (position + 1) / ORDER.length;
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        tessellator.addVertexWithUV(x, y + SIZE, 0, u0, 1);
        tessellator.addVertexWithUV(x + SIZE, y + SIZE, 0, u1, 1);
        tessellator.addVertexWithUV(x + SIZE, y, 0, u1, 0);
        tessellator.addVertexWithUV(x, y, 0, u0, 0);
        tessellator.draw();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void fill(int x, int y, int width, int height, int colour) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(
            ((colour >> 16) & 0xFF) / 255.0F,
            ((colour >> 8) & 0xFF) / 255.0F,
            (colour & 0xFF) / 255.0F,
            ((colour >>> 24) & 0xFF) / 255.0F);
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        tessellator.addVertex(x, y + height, 0);
        tessellator.addVertex(x + width, y + height, 0);
        tessellator.addVertex(x + width, y, 0);
        tessellator.addVertex(x, y, 0);
        tessellator.draw();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    /** One pixel of border, drawn as four thin fills so the icon keeps its full size. */
    private static void outline(int x, int y, int width, int height, int colour) {
        fill(x, y, width, 1, colour);
        fill(x, y + height - 1, width, 1, colour);
        fill(x, y, 1, height, colour);
        fill(x + width - 1, y, 1, height, colour);
    }

    /**
     * The explanation, kept inside the recipe page's own width.
     *
     * <p>
     * The row hangs at the bottom of the panel, so the box opens upwards; it is wrapped to the page's width and clamped
     * to the page's columns so it never leaves the panel sideways.
     * </p>
     */
    private static void drawTooltip(int x, int y, int position, boolean[] states, Point origin, HandlerInfo info) {
        List<String> lines = lines(position, states);
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        List<String> wrapped = new ArrayList<>();
        for (String line : lines) {
            if (font.getStringWidth(line) <= TOOLTIP_WIDTH) {
                wrapped.add(line);
                continue;
            }
            wrapped.addAll(font.listFormattedStringToWidth(line, TOOLTIP_WIDTH));
        }
        int width = 0;
        for (String line : wrapped) width = Math.max(width, font.getStringWidth(line));
        width += 6;
        int height = wrapped.size() * 10 + 5;
        int left = Math.max(origin.x + 2, Math.min(x, origin.x + info.getWidth() - width - 2));
        int top = y - height - 3;
        if (top < origin.y + 2) top = y + SIZE + 3;
        fill(left - 1, top - 1, width + 2, height + 2, TOOLTIP_BORDER);
        fill(left, top, width, height, TOOLTIP_BACKGROUND);
        int lineY = top + 2;
        for (int index = 0; index < wrapped.size(); index++) {
            font.drawStringWithShadow(wrapped.get(index), left + 3, lineY, index == 0 ? 0xFFFFFF : 0xA0A0A0);
            lineY += 10;
        }
    }

    /** Two lines only: what the switch is called and what the current state does. */
    private static List<String> lines(int position, boolean[] states) {
        byte button = ORDER[position];
        boolean on = position < states.length && states[position];
        List<String> lines = new ArrayList<>(2);
        lines.add(
            translate(title(button)) + "：" + translate(on ? "nei.neipattern.option.on" : "nei.neipattern.option.off"));
        lines.add(translate(description(button) + (on ? ".on" : ".off")));
        return lines;
    }

    private static String title(byte button) {
        switch (button) {
            case EncodeSettings.REFINE:
                return "nei.neipattern.option.refine.title";
            case EncodeSettings.CRAFTABLE_FIRST:
                return "nei.neipattern.option.craftable.title";
            case EncodeSettings.HIGHLIGHT:
                return "nei.neipattern.option.highlight.title";
            case EncodeSettings.SUBSTITUTION:
                return "nei.neipattern.option.substitution.title";
            case EncodeSettings.PAUSE_CYCLING:
                return "nei.neipattern.option.pause_cycling.title";
            default:
                return "nei.neipattern.option.be_substitution.title";
        }
    }

    private static String description(byte button) {
        switch (button) {
            case EncodeSettings.REFINE:
                return "nei.neipattern.option.refine";
            case EncodeSettings.CRAFTABLE_FIRST:
                return "nei.neipattern.option.craftable";
            case EncodeSettings.HIGHLIGHT:
                return "nei.neipattern.option.highlight";
            case EncodeSettings.SUBSTITUTION:
                return "nei.neipattern.option.substitution";
            case EncodeSettings.PAUSE_CYCLING:
                return "nei.neipattern.option.pause_cycling";
            default:
                return "nei.neipattern.option.be_substitution";
        }
    }

    private static String translate(String key) {
        return StatCollector.translateToLocal(key);
    }
}
