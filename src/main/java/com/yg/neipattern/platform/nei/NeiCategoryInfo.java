package com.yg.neipattern.platform.nei;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.yg.neipattern.platform.gt.NativeGregTech;
import com.yg.neipattern.platform.gt.upload.GtNeiRoutes;

import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.RecipeCatalysts;
import codechicken.nei.recipe.ShapedRecipeHandler;

/**
 * The category identity of a NEI page: GregTech's recipe map and selection circuit, the tab name, and the catalysts.
 *
 * <p>
 * Both the recipe fill hook and the encode button read their route evidence here, so an encoded pattern and a filled
 * terminal draft are described by exactly the same strings. GregTech types stay behind {@link NativeGregTech}.
 * </p>
 */
public final class NeiCategoryInfo {

    private NeiCategoryInfo() {}

    /** Recipe map id and selection circuit of one page; both empty when the page is not a GregTech recipe. */
    public static final class Route {

        public final String map;
        public final ItemStack circuit;

        Route(String map, ItemStack circuit) {
            this.map = map == null ? "" : map;
            this.circuit = circuit;
        }
    }

    public static Route route(IRecipeHandler handler, int recipeIndex) {
        if (!NativeGregTech.isAvailable()) return new Route("", null);
        try {
            GtNeiRoutes.Hint hint = GtNeiRoutes.read(handler, recipeIndex);
            return hint == null ? new Route("", null) : new Route(hint.map(), hint.circuit());
        } catch (RuntimeException | LinkageError unreadable) {
            return new Route("", null);
        }
    }

    /** The selected category's full catalyst directory; GT's map already includes alternate/mega controllers. */
    public static List<ItemStack> machineTypes(IRecipeHandler handler, String map) {
        if (handler == null || map != null && !map.isEmpty()) return Collections.emptyList();
        List<ItemStack> types = new ArrayList<>();
        try {
            for (var catalyst : RecipeCatalysts.getRecipeCatalysts(handler)) {
                if (catalyst == null || catalyst.items == null) continue;
                for (ItemStack type : catalyst.items) {
                    if (type == null || type.getItem() == null) continue;
                    boolean duplicate = false;
                    for (ItemStack known : types)
                        if (known.isItemEqual(type) && ItemStack.areItemStackTagsEqual(known, type)) duplicate = true;
                    if (!duplicate) {
                        ItemStack copy = type.copy();
                        copy.stackSize = 1;
                        types.add(copy);
                    }
                    // A partial directory could hide a second compatible machine. Use explicit bindings instead.
                    if (types.size() > 128) return Collections.emptyList();
                }
            }
        } catch (RuntimeException | LinkageError unavailable) {
            return Collections.emptyList();
        }
        return types;
    }

    /** NEI's handler identity and overlay distinguish categories without depending on the display language. */
    public static String categoryId(IRecipeHandler handler, String map) {
        if (handler == null || handler instanceof ShapedRecipeHandler) return "";
        if (map != null && !map.trim()
            .isEmpty()) return "gt:" + map.trim();
        String overlay = "";
        try {
            String value = handler.getOverlayIdentifier();
            if (value != null) overlay = value.trim();
        } catch (RuntimeException | LinkageError unreadable) { /* The handler ID is still usable. */ }
        if ("crafting".equals(overlay) || "crafting2x2".equals(overlay)) return "";
        String id = handler.getClass()
            .getName();
        try {
            String value = handler.getHandlerId();
            if (value != null && !value.trim()
                .isEmpty()) id = value.trim();
        } catch (RuntimeException | LinkageError unreadable) { /* Legacy handler: use its class. */ }
        return "nei:" + id.length() + ":" + id + overlay;
    }

    /** NEI's tab name for machine recipes; crafting-table recipes name no machine and would only hide targets. */
    public static String category(IRecipeHandler handler) {
        try {
            if (handler == null || handler instanceof ShapedRecipeHandler) return "";
            String overlay = handler.getOverlayIdentifier();
            if ("crafting".equals(overlay) || "crafting2x2".equals(overlay)) return "";
            String name = handler.getRecipeName();
            if (name == null) return "";
            String plain = EnumChatFormatting.getTextWithoutFormattingCodes(name);
            plain = plain == null ? ""
                : plain.replaceAll("§.?", "")
                    .trim();
            return plain.length() > 128 ? plain.substring(0, 128) : plain;
        } catch (RuntimeException | LinkageError unreadable) {
            return "";
        }
    }
}
