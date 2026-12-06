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

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.yg.neipattern.Config;
import com.yg.neipattern.compat.proghatches.circuit.ProgrammingCircuit;
import com.yg.neipattern.compat.proghatches.circuit.ProgrammingToolkit;
import com.yg.neipattern.recipe.EncodeRecipe;
import com.yg.neipattern.recipe.PageDescriptor;
import com.yg.neipattern.recipe.PatternSignature;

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
 * server, so hovering changes nothing but the pattern preview drawn at the pointer: the colour means one thing only. A
 * successful upload paints it blue at once and the next scan confirms it.
 * </p>
 *
 * <p>
 * Hovering also publishes which page the pointer is on, which is what stops that page from cycling its "any of these"
 * ingredients while the player is aiming at the button (see {@link RecipeCycleFreeze}).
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
     * The page whose button is under the mouse, published by {@link #draw} and read later in the same frame by the
     * preview.
     */
    public static final class Hover {

        public final GuiRecipe<?> gui;
        public final int index;
        /** The variant this page is drawn as, so the preview reads the same pattern the click would write. */
        public final EncodeRecipe.Variant variant;

        private Hover(GuiRecipe<?> gui, int index, EncodeRecipe.Variant variant) {
            this.gui = gui;
            this.index = index;
            this.variant = variant;
        }
    }

    public static Hover hovered() {
        return hovered;
    }

    public static void draw(GuiRecipe<?> gui, HandlerInfo info) {
        hovered = null;
        // Cleared before any guard: a frame that cannot draw the buttons must not leave a page frozen.
        RecipeCycleFreeze.publish(-1);
        if (!Config.neiEncodeButton || gui == null) return;
        IRecipeHandler handler = gui.getHandler();
        if (handler == null) return;
        int anchorY = anchorY(info);
        int mouseOver = hit(gui, anchorY);
        // The page under the pointer stops rotating its alternatives from here on; NEI reads this on its own cycle
        // boundary, which is also why a click can no longer land on an alternative the player was not looking at.
        RecipeCycleFreeze.publish(mouseOver);
        EncodeRecipe.Variant variant = currentVariant();
        for (int index : indices(gui)) {
            if (!NeiRecipeReader.hasRecipe(handler, index)) continue;
            Point origin = gui.getRecipePosition(index);
            if (origin == null || origin.x == 0 && origin.y == 0) continue;
            PageDescriptor page = PageDescriptors.of(gui, index, variant);
            boolean markIngredients = index == mouseOver;
            // Registering a descriptor that had to be trimmed rewrites its own key, so the key every answer below is
            // looked up with is read after the registration, not before it.
            NeiEncodeClient.want(page == null ? PatternSignature.NONE : page.key, page, markIngredients);
            long pageKey = page == null ? PatternSignature.NONE : page.key;
            int pageWidth = info == null ? 0 : info.getWidth();
            int pageHeight = info == null ? 0 : info.getHeight();
            // The alternative the server picked is what a click encodes, so the page shows it too: without that, a page
            // cycling through an ingredient the network cannot make would give the switch nothing to show.
            if (page != null && EncodeSettings.craftableFirst()) {
                PreferredStacks
                    .draw(origin.x, origin.y, page, NeiEncodeClient.preferred(pageKey), pageWidth, pageHeight);
            }
            // The ingredients are marked only while the pointer rests on this page's own encode button: a page that is
            // merely on screen stays unmarked, and the mark cannot blink because nothing about it depends on time.
            if (markIngredients && page != null && EncodeSettings.highlight()) {
                SlotHighlights.draw(origin.x, origin.y, page, NeiEncodeClient.mask(pageKey), pageWidth, pageHeight);
            }
            boolean present = NeiEncodeClient.present(pageKey);
            int x = origin.x + ANCHOR_X, y = origin.y + anchorY;
            if (index == mouseOver) hovered = new Hover(gui, index, variant);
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
        EncodeRecipe.Variant variant = EncodeRecipe.Variant.PLAIN;
        if (ctrlDown() && Config.neiEncodeProgrammingCircuit && ProgrammingCircuit.isAvailable()) {
            variant = circuitsVariant();
            if (variant == EncodeRecipe.Variant.PLAIN) {
                message("chat.neipattern.encode.need_toolkit", EnumChatFormatting.RED);
                return true;
            }
        }
        EncodeRecipe draft = PageDescriptors.draft(gui, index, variant);
        if (draft == null || !draft.isEncodable()) {
            message("chat.neipattern.encode.failed", EnumChatFormatting.RED);
            return true;
        }
        PageDescriptor page = PageDescriptors.of(gui, index, variant);
        // Register the descriptor first, so the server applies the same representative choice the page already shows.
        // Both messages travel on one channel, in order.
        NeiEncodeClient.want(page == null ? PatternSignature.NONE : page.key, page, true);
        // A descriptor that had to be trimmed rewrites its key; the request must carry the key the server kept.
        long pageKey = page == null ? PatternSignature.NONE : page.key;
        // Uploading is what a plain click does; Shift is the way to hold it back to a pattern in hand. The two
        // modifiers do not interfere: Ctrl only decides the shape of the recipe, so Ctrl+Shift writes the circuit
        // variant and still leaves the upload out.
        NeiEncodeClient.send(draft, !shiftDown(), pageKey);
        return true;
    }

    private static boolean ctrlDown() {
        return Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
    }

    private static boolean shiftDown() {
        return Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
    }

    /**
     * The variant the button and the preview use right now: the circuit one only while Ctrl is held and the carried
     * toolkit asks for it, otherwise the page exactly as NEI draws it.
     */
    public static EncodeRecipe.Variant currentVariant() {
        return ctrlDown() ? circuitsVariant() : EncodeRecipe.Variant.PLAIN;
    }

    /**
     * The variant the carried toolkit asks for, or {@link EncodeRecipe.Variant#PLAIN} when it is absent, disabled or
     * the feature is switched off.
     *
     * <p>
     * The toolkit answers for itself: carrying it in the inventory, a baubles slot or Tinker's armour slots is what
     * makes the mode readable, and mode 0 (disabled) is indistinguishable from not carrying it.
     * </p>
     *
     * <p>
     * Both of its working modes mean the same thing here. A page whose inputs are kept instead of consumed has those
     * inputs replaced by the circuits that stand for them; a page with nothing to replace gets one empty circuit
     * instead, which is how a machine is told to clear the configuration the previous pattern left behind. GregTech
     * pages are processing recipes, so this never reaches a crafting grid.
     * </p>
     */
    public static EncodeRecipe.Variant circuitsVariant() {
        if (!Config.neiEncodeProgrammingCircuit || !ProgrammingToolkit.isAvailable()) return EncodeRecipe.Variant.PLAIN;
        switch (ProgrammingToolkit.mode()) {
            case ProgrammingToolkit.CONVERT:
            case ProgrammingToolkit.CONVERT_AND_RESET:
                return EncodeRecipe.Variant.CIRCUITS;
            default:
                return EncodeRecipe.Variant.PLAIN;
        }
    }

    /**
     * Same stacking NEI uses for its overlay and favourite buttons, one step higher.
     *
     * <p>
     * NEI places those buttons at {@code h - 18} where {@code h} is the recipe widget's height, and that height
     * includes the handler's y-shift ({@code HandlerInfo.getYShift()}). The page origin this is added to already
     * carries the same shift - {@code GuiRecipe.getRecipePosition} adds it - so adding it again here would push the
     * button one shift too low. GregTech is the handler that makes this visible: it shifts every recipe page by 8.
     * </p>
     */
    static int anchorY(HandlerInfo info) {
        if (info == null) return 1;
        int bottom = info.getHeight() - 18;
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

    private static void message(String key, EnumChatFormatting colour) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return;
        ChatComponentTranslation message = new ChatComponentTranslation(key);
        message.getChatStyle()
            .setColor(colour);
        player.addChatMessage(message);
    }
}
