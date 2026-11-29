package com.yg.neipattern.platform.nei.encode;

import java.util.LinkedHashMap;
import java.util.Map;

import com.yg.neipattern.recipe.EncodeRecipe;
import com.yg.neipattern.recipe.PageDescriptor;

import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.IRecipeHandler;

/**
 * The page under the mouse, read once every few frames instead of on every frame.
 *
 * <p>
 * NEI redraws a recipe page many times a second, and reading a page means walking its slots and hashing the item
 * identity of every alternative in every slot. The descriptor only changes when NEI cycles the alternative it shows or
 * the player turns to another page, so the read is cached briefly. A quarter of a second is short enough that the
 * buttons still follow the cycling, and long enough that the frame does no work at all.
 * </p>
 */
public final class PageDescriptors {

    private static final long CACHE_MILLIS = 250L;
    private static final int MAX_ENTRIES = 64;

    private static final Map<String, Entry> CACHE = new LinkedHashMap<>();

    private PageDescriptors() {}

    /** The descriptor of one page, or null when the page cannot be read as a pattern. */
    public static PageDescriptor of(GuiRecipe<?> gui, int index, EncodeRecipe.Variant variant) {
        Entry entry = entry(gui, index, variant);
        return entry == null ? null : entry.page;
    }

    /** The draft behind the same page, cached together with the descriptor so a click reads nothing twice. */
    public static EncodeRecipe draft(GuiRecipe<?> gui, int index, EncodeRecipe.Variant variant) {
        Entry entry = entry(gui, index, variant);
        return entry == null ? null : entry.draft;
    }

    /** The descriptor for a key the server asked about again, so it can be re-sent without re-reading the page. */
    public static PageDescriptor cached(long key) {
        if (key == 0L) return null;
        for (Entry entry : CACHE.values()) {
            if (entry.page != null && entry.page.key == key) return entry.page;
        }
        return null;
    }

    private static Entry entry(GuiRecipe<?> gui, int index, EncodeRecipe.Variant variant) {
        if (gui == null) return null;
        IRecipeHandler handler = gui.getHandler();
        if (handler == null) return null;
        String id = System.identityHashCode(handler) + "#" + index + "#" + (variant == null ? 0 : variant.ordinal());
        Entry cached = CACHE.get(id);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.builtAt < CACHE_MILLIS) return cached;
        EncodeRecipe draft;
        try {
            draft = NeiRecipeReader.read(handler, index, variant);
        } catch (RuntimeException | LinkageError unreadable) {
            draft = null;
        }
        Entry entry = new Entry(draft, now);
        if (CACHE.size() > MAX_ENTRIES) CACHE.clear();
        CACHE.put(id, entry);
        return entry;
    }

    private static final class Entry {

        final EncodeRecipe draft;
        final PageDescriptor page;
        final long builtAt;

        Entry(EncodeRecipe draft, long builtAt) {
            this.draft = draft;
            this.page = draft == null ? null : PageDescriptor.of(draft);
            this.builtAt = builtAt;
        }
    }
}
