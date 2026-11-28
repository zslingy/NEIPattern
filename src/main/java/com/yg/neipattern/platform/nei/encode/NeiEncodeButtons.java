package com.yg.neipattern.platform.nei.encode;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.yg.neipattern.Config;
import com.yg.neipattern.recipe.EncodeRecipe;

import codechicken.nei.NEIClientConfig;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.HandlerInfo;
import codechicken.nei.recipe.IRecipeHandler;

/**
 * The encode button drawn on every NEI recipe page.
 *
 * <p>
 * One button per visible recipe, stacked directly above NEI's own overlay and favourite buttons so it reads as part of
 * NEI instead of floating in the recipe. The anchor is computed the way {@code RecipeWidget} places those two buttons:
 * the column is always 154 px into the page, and each button occupies 12 px plus a 1 px gap.
 * </p>
 *
 * <p>
 * The button is blue when the player's network already holds a pattern for that recipe. That answer comes from the
 * server, so hovering changes nothing but the tooltip and the pattern preview drawn next to the button: the colour
 * means one thing only.
 * </p>
 */
public final class NeiEncodeButtons {

    public static final int SIZE = 12;
    /** NEI's button column, relative to the recipe page origin. */
    private static final int ANCHOR_X = 166 - SIZE;
    /** NEI stacks its two buttons from the page bottom upwards, 13 px apart. */
    private static final int STACK_STEP = 13;
    private static final ResourceLocation TEXTURE = new ResourceLocation(
        "neipattern",
        "textures/gui/encode_button.png");
    private static final ResourceLocation PRESENT = new ResourceLocation(
        "neipattern",
        "textures/gui/encode_button_present.png");
    /** A single click can produce two packets' worth of work; ignore the second one. */
    private static final long CLICK_COOLDOWN_MILLIS = 400L;

    private static long lastClickAt;
    /** Published by {@link #draw}, read later in the same frame by the preview panel. */
    private static Hover hovered;

    private NeiEncodeButtons() {}

    /**
     * The button under the mouse, described both in page coordinates and as an offset from the mouse.
     *
     * <p>
     * The encode button is drawn inside the GUI's translated pass, while the preview is painted later from screen
     * space. Rather than reaching for {@code guiLeft} (a protected field, and one an inherited shadow cannot resolve),
     * the mouse offset is stored: NEI reports the mouse in page coordinates, and the mouse is by definition inside the
     * button, so {@code screenMouse - offset} is the page origin on screen.
     * </p>
     */
    public static final class Hover {

        public final GuiRecipe<?> gui;
        public final int index;
        private final int pageX, pageY, mouseOffsetX, mouseOffsetY;

        private Hover(GuiRecipe<?> gui, int index, int pageX, int pageY, int mouseOffsetX, int mouseOffsetY) {
            this.gui = gui;
            this.index = index;
            this.pageX = pageX;
            this.pageY = pageY;
            this.mouseOffsetX = mouseOffsetX;
            this.mouseOffsetY = mouseOffsetY;
        }

        public int screenX(int mouseX) {
            return mouseX - mouseOffsetX + pageX;
        }

        public int screenY(int mouseY) {
            return mouseY - mouseOffsetY + pageY;
        }
    }

    public static Hover hovered() {
        return hovered;
    }

    public static void draw(GuiRecipe<?> gui, HandlerInfo info) {
        hovered = null;
        if (!Config.neiEncodeButton || gui == null) return;
        IRecipeHandler handler = gui.getHandler();
        if (handler == null) return;
        int anchorY = anchorY(info);
        int mouseOver = hit(gui, anchorY);
        for (int index : indices(gui)) {
            if (!NeiRecipeReader.hasRecipe(handler, index)) continue;
            Point origin = gui.getRecipePosition(index);
            if (origin == null || origin.x == 0 && origin.y == 0) continue;
            long signature = RecipeSignatures.of(gui, index);
            boolean present = NeiEncodeClient.present(signature);
            if (!present) NeiEncodeClient.want(signature);
            int x = origin.x + ANCHOR_X, y = origin.y + anchorY;
            if (index == mouseOver) {
                Point mouse = gui.getRecipeMousePosition(index);
                if (mouse != null) hovered = new Hover(gui, index, x, y, origin.x + mouse.x, origin.y + mouse.y);
            }
            drawButton(x, y, present);
        }
    }

    /** Returns true when the click was this button's, so NEI never sees it. */
    public static boolean click(GuiRecipe<?> gui, HandlerInfo info) {
        if (!Config.neiEncodeButton || gui == null) return false;
        int index = hit(gui, anchorY(info));
        if (index < 0) return false;
        long now = System.currentTimeMillis();
        if (now - lastClickAt < CLICK_COOLDOWN_MILLIS) return true;
        lastClickAt = now;
        IRecipeHandler handler = gui.getHandler();
        EncodeRecipe draft;
        try {
            draft = NeiRecipeReader.read(handler, index);
        } catch (RuntimeException | LinkageError unreadable) {
            draft = null;
        }
        if (draft == null || !draft.isEncodable()) {
            message("chat.neipattern.encode.failed", EnumChatFormatting.RED);
            return true;
        }
        NeiEncodeClient.send(
            draft,
            Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT),
            RecipeSignatures.of(gui, index));
        return true;
    }

    /**
     * Adds this button's lines to NEI's own tooltip.
     *
     * <p>
     * NEI draws the tooltip after the recipe page, so a tooltip painted during the foreground pass is always covered.
     * Appending to NEI's list puts the lines inside the tooltip NEI draws last, which also keeps them readable when a
     * recipe ingredient sits under the button.
     * </p>
     */
    public static List<String> tooltip(GuiRecipe<?> gui, HandlerInfo info, List<String> lines) {
        if (!Config.neiEncodeButton || gui == null) return lines;
        int index = hit(gui, anchorY(info));
        if (index < 0) return lines;
        List<String> result = lines == null ? new ArrayList<String>() : lines;
        result.add(EnumChatFormatting.AQUA + translate("nei.neipattern.encode.tooltip"));
        result.add(EnumChatFormatting.GRAY + translate("nei.neipattern.encode.tooltip.shift"));
        if (NeiEncodeClient.present(RecipeSignatures.of(gui, index)))
            result.add(EnumChatFormatting.GREEN + translate("nei.neipattern.encode.tooltip.present"));
        return result;
    }

    /** Same stacking NEI uses for its overlay and favourite buttons, one step higher. */
    static int anchorY(HandlerInfo info) {
        if (info == null) return 1;
        int bottom = info.getHeight() + info.getYShift() - 18;
        int y = bottom;
        if (info.getShowOverlayButton()) y -= STACK_STEP;
        if (favoritesEnabled() && info.getShowFavoritesButton()) y -= STACK_STEP;
        return Math.max(1, y);
    }

    private static boolean favoritesEnabled() {
        try {
            return NEIClientConfig.favoritesEnabled();
        } catch (RuntimeException | LinkageError unavailable) {
            return true;
        }
    }

    private static int hit(GuiRecipe<?> gui, int anchorY) {
        IRecipeHandler handler = gui.getHandler();
        if (handler == null) return -1;
        for (int index : indices(gui)) {
            if (!NeiRecipeReader.hasRecipe(handler, index)) continue;
            Point origin = gui.getRecipePosition(index);
            if (origin == null || origin.x == 0 && origin.y == 0) continue;
            Point mouse = gui.getRecipeMousePosition(index);
            if (mouse == null) continue;
            if (mouse.x >= ANCHOR_X && mouse.x < ANCHOR_X + SIZE && mouse.y >= anchorY && mouse.y < anchorY + SIZE)
                return index;
        }
        return -1;
    }

    private static List<Integer> indices(GuiRecipe<?> gui) {
        try {
            List<Integer> indices = gui.getRecipeIndices();
            if (indices == null) return new ArrayList<>();
            return indices;
        } catch (RuntimeException | LinkageError unreadable) {
            return new ArrayList<>();
        }
    }

    private static void drawButton(int x, int y, boolean present) {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(present ? PRESENT : TEXTURE);
        // The vanilla blit maps coordinates onto a 256x256 sheet; this icon is 12x12, so it is drawn with its own UVs.
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        tessellator.addVertexWithUV(x, y + SIZE, 0, 0, 1);
        tessellator.addVertexWithUV(x + SIZE, y + SIZE, 0, 1, 1);
        tessellator.addVertexWithUV(x + SIZE, y, 0, 1, 0);
        tessellator.addVertexWithUV(x, y, 0, 0, 0);
        tessellator.draw();
    }

    private static String translate(String key) {
        return StatCollector.translateToLocal(key);
    }

    private static void message(String key, EnumChatFormatting colour) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return;
        ChatComponentTranslation message = new ChatComponentTranslation(key);
        message.getChatStyle()
            .setColor(colour);
        player.addChatMessage(message);
    }
}
