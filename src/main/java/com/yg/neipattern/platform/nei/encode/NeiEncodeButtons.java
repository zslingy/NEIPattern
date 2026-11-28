package com.yg.neipattern.platform.nei.encode;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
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

import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.IRecipeHandler;

/**
 * The encode button drawn on every NEI recipe page.
 *
 * <p>
 * One button per visible recipe, at the top right of that recipe's own area. Hover and hit testing use NEI's own
 * recipe-relative mouse position, so the button follows scrolling, paging and per-handler page sizes without reading a
 * single GUI offset.
 * </p>
 */
public final class NeiEncodeButtons {

    public static final int SIZE = 12;
    private static final int MARGIN = 1;
    private static final ResourceLocation TEXTURE = new ResourceLocation(
        "neipattern",
        "textures/gui/encode_button.png");
    private static final ResourceLocation HOVERED = new ResourceLocation(
        "neipattern",
        "textures/gui/encode_button_hovered.png");
    /** A single click can produce two packets' worth of work; ignore the second one. */
    private static final long CLICK_COOLDOWN_MILLIS = 400L;

    private static long lastClickAt;

    private NeiEncodeButtons() {}

    public static void draw(GuiRecipe<?> gui, int pageWidth) {
        if (!Config.neiEncodeButton || gui == null) return;
        IRecipeHandler handler = gui.getHandler();
        if (handler == null) return;
        int hovered = hit(gui, pageWidth);
        for (int index : indices(gui)) {
            if (!NeiRecipeReader.hasRecipe(handler, index)) continue;
            Point origin = gui.getRecipePosition(index);
            if (origin == null || origin.x == 0 && origin.y == 0) continue;
            drawButton(origin.x + offsetX(pageWidth), origin.y + MARGIN, index == hovered);
        }
        if (hovered >= 0) drawTooltip(gui, hovered);
    }

    /** Returns true when the click was this button's, so NEI never sees it. */
    public static boolean click(GuiRecipe<?> gui, int pageWidth) {
        if (!Config.neiEncodeButton || gui == null) return false;
        int index = hit(gui, pageWidth);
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
        NeiEncodeClient.send(draft, Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT));
        return true;
    }

    private static int hit(GuiRecipe<?> gui, int pageWidth) {
        IRecipeHandler handler = gui.getHandler();
        if (handler == null) return -1;
        for (int index : indices(gui)) {
            if (!NeiRecipeReader.hasRecipe(handler, index)) continue;
            Point origin = gui.getRecipePosition(index);
            if (origin == null || origin.x == 0 && origin.y == 0) continue;
            Point mouse = gui.getRecipeMousePosition(index);
            if (mouse == null) continue;
            int x = offsetX(pageWidth), y = MARGIN;
            if (mouse.x >= x && mouse.x < x + SIZE && mouse.y >= y && mouse.y < y + SIZE) return index;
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

    private static int offsetX(int pageWidth) {
        return Math.max(0, pageWidth - SIZE - MARGIN);
    }

    private static void drawButton(int x, int y, boolean hovered) {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(hovered ? HOVERED : TEXTURE);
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

    private static void drawTooltip(GuiRecipe<?> gui, int index) {
        Point origin = gui.getRecipePosition(index);
        Point mouse = gui.getRecipeMousePosition(index);
        if (origin == null || mouse == null) return;
        List<String> lines = new ArrayList<>();
        lines.add(StatCollector.translateToLocal("nei.neipattern.encode.tooltip"));
        lines.add(StatCollector.translateToLocal("nei.neipattern.encode.tooltip.shift"));
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        int width = 0;
        for (String line : lines) width = Math.max(width, font.getStringWidth(line));
        int x = origin.x + mouse.x + 8, y = origin.y + mouse.y + 4;
        Gui.drawRect(x, y, x + width + 6, y + lines.size() * 10 + 4, 0xF0100010);
        Gui.drawRect(x, y, x + width + 6, y + 1, 0xFF505000);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        for (int line = 0; line < lines.size(); line++)
            font.drawStringWithShadow(lines.get(line), x + 3, y + 3 + line * 10, line == 0 ? 0x55FFFF : 0xAAAAAA);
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
