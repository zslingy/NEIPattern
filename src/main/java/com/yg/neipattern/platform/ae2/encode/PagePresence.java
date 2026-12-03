package com.yg.neipattern.platform.ae2.encode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;

import com.yg.neipattern.recipe.DraftStack;
import com.yg.neipattern.recipe.PageDescriptor;
import com.yg.neipattern.recipe.PatternSignature;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEStack;

/**
 * Answers the recipe-page buttons for one page: is this pattern installed, and which ingredients can be made?
 *
 * <p>
 * Both answers need the page's whole groups of alternatives, which is why the client registers a descriptor first. The
 * same descriptor is used by the encode request, so the colour the button shows and the pattern a click writes always
 * come out of one decision.
 * </p>
 *
 * <p>
 * Two questions the button can ask, only one of which needs a search. "Same pattern" is a fingerprint lookup in AE2's
 * catalog. "Some representative of this page is installed" cannot be a lookup - the stored pattern names one item per
 * slot while the page names a group - so it walks only the patterns that produce this page's output, and checks that
 * the
 * groups can supply what the pattern asks for. A page's output usually has a handful of patterns, not thousands.
 * </p>
 */
public final class PagePresence {

    /** How many visited pages are remembered per player; browsing NEI touches a page or two at a time. */
    private static final int MAX_PAGES = 48;
    /** Budget for the alternative-matching recursion, so one pathological page cannot stall the server. */
    private static final int MAX_MATCH_STEPS = 4096;
    /** The highlight mask is a bit per slot and never wider than this. */
    private static final int MAX_MASK_BITS = 128;
    /** Word count of the mask on the wire; kept equal to the packet's own constant. */
    private static final int MAX_MASK_WORDS = MAX_MASK_BITS / 64;

    private static final Map<UUID, LinkedHashMap<Long, PageDescriptor>> PAGES = new HashMap<>();

    private PagePresence() {}

    public static void store(EntityPlayerMP player, PageDescriptor page) {
        if (player == null || page == null || page.key == PatternSignature.NONE) return;
        LinkedHashMap<Long, PageDescriptor> map = pages(player);
        if (map.size() >= MAX_PAGES && !map.containsKey(page.key)) {
            Long oldest = null;
            for (Long key : map.keySet()) {
                oldest = key;
                break;
            }
            if (oldest != null) map.remove(oldest);
        }
        map.put(page.key, page);
    }

    public static PageDescriptor page(EntityPlayerMP player, long key) {
        if (player == null) return null;
        return pages(player).get(key);
    }

    public static void forget(EntityPlayer player) {
        if (player != null) PAGES.remove(player.getUniqueID());
    }

    public static void forget(UUID player) {
        if (player != null) PAGES.remove(player);
    }

    public static void clear() {
        PAGES.clear();
    }

    private static LinkedHashMap<Long, PageDescriptor> pages(EntityPlayerMP player) {
        UUID id = player.getUniqueID();
        LinkedHashMap<Long, PageDescriptor> map = PAGES.get(id);
        if (map == null) {
            map = new LinkedHashMap<>(MAX_PAGES, 0.75F, true);
            PAGES.put(id, map);
        }
        return map;
    }

    /** The answer for one page. */
    public static final class Answer {

        /** False when the server has no descriptor for this key yet; the client then sends it and asks again. */
        public boolean known;
        public boolean present;
        /** Per-slot "some alternative can be made", inputs first then outputs; null when not asked for. */
        public long[] mask;
        /**
         * Per input slot, the index of the alternative the page should show and encode with, or {@code -1}; null when
         * the option is off or the network holds no pattern at all.
         */
        public byte[] preferred;
    }

    public static Answer answer(EntityPlayerMP player, long key, boolean refine, boolean craftableFirst,
        boolean wantMask) {
        Answer result = new Answer();
        PageDescriptor page = page(player, key);
        if (page == null) return result;
        result.known = true;
        PatternPresence.Catalog catalog = PatternPresence.catalog(player);
        if (catalog.isEmpty()) return result;

        List<DraftStack> inputs = chosen(page.inputs, catalog, craftableFirst);
        List<DraftStack> outputs = chosen(page.outputs, catalog, false);
        result.present = catalog.holds(PatternSignature.ofStacks(inputs, outputs));
        // Ignoring which alternative the page shows is a different question: the network may hold the pattern with a
        // representative the page is not drawing at this moment.
        if (!result.present && !refine) result.present = anyRepresentative(page, catalog);
        if (wantMask) result.mask = mask(page, catalog);
        // The client draws this alternative in the slot and a click encodes it, so the choice is made once, here.
        if (craftableFirst) result.preferred = preferred(page.inputs, catalog);
        return result;
    }

    /** One byte per ingredient slot: the alternative to draw and encode, or {@link EncodePolicy#NONE}. */
    private static byte[] preferred(List<PageDescriptor.Slot> slots, PatternPresence.Catalog catalog) {
        byte[] preferred = new byte[slots.size()];
        for (int index = 0; index < preferred.length; index++) {
            int chosen = EncodePolicy.preferredIndex(slots.get(index), catalog, true);
            preferred[index] = chosen < 0 || chosen > Byte.MAX_VALUE ? (byte) EncodePolicy.NONE : (byte) chosen;
        }
        return preferred;
    }

    private static List<DraftStack> chosen(List<PageDescriptor.Slot> slots, PatternPresence.Catalog catalog,
        boolean craftableFirst) {
        List<DraftStack> stacks = new ArrayList<>(slots.size());
        for (PageDescriptor.Slot slot : slots) stacks.add(EncodePolicy.choose(slot, catalog, craftableFirst));
        return stacks;
    }

    /**
     * Is a pattern installed whose every slot names one of the page's alternatives?
     *
     * <p>
     * Only the patterns producing this page's output can be it, so the search starts from the catalog's own output
     * index instead of the whole network. Outputs must match exactly; the inputs are matched as a group, which is what
     * "NEI is showing another representative" means.
     * </p>
     */
    private static boolean anyRepresentative(PageDescriptor page, PatternPresence.Catalog catalog) {
        List<DraftStack> outputs = chosen(page.outputs, catalog, false);
        Map<String, Long> wanted = tokens(outputs);
        if (wanted.isEmpty()) return false;
        String anchor = null;
        for (String token : wanted.keySet()) {
            anchor = token;
            break;
        }
        if (anchor == null) return false;
        for (ICraftingPatternDetails details : catalog.producing(anchor)) {
            if (!outputsMatch(details, wanted)) continue;
            if (inputsMatch(details, page.inputs)) return true;
        }
        return false;
    }

    private static boolean outputsMatch(ICraftingPatternDetails details, Map<String, Long> wanted) {
        Map<String, Long> produced;
        try {
            produced = tokens(details.getCondensedAEOutputs());
        } catch (RuntimeException | LinkageError unreadable) {
            return false;
        }
        return produced.equals(wanted);
    }

    private static boolean inputsMatch(ICraftingPatternDetails details, List<PageDescriptor.Slot> slots) {
        Map<String, Long> need;
        try {
            need = tokens(details.getCondensedAEInputs());
        } catch (RuntimeException | LinkageError unreadable) {
            return false;
        }
        List<PageDescriptor.Slot> filled = new ArrayList<>(slots.size());
        for (PageDescriptor.Slot slot : slots) if (!slot.isEmpty()) filled.add(slot);
        return cover(filled, 0, new HashMap<>(need), new int[] { MAX_MATCH_STEPS });
    }

    /**
     * Can the page's slots supply exactly what the pattern asks for?
     *
     * <p>
     * A slot may offer several items and a pattern may need the same item in several slots, so this is a small
     * assignment problem rather than a sum. It is solved depth-first with a step budget: real pages settle on the first
     * or second branch, and a page that does not must not be able to spin the server thread.
     * </p>
     */
    private static boolean cover(List<PageDescriptor.Slot> slots, int index, Map<String, Long> remaining,
        int[] budget) {
        if (budget[0]-- <= 0) return false;
        if (index >= slots.size()) {
            for (Long left : remaining.values()) if (left != null && left != 0L) return false;
            return true;
        }
        PageDescriptor.Slot slot = slots.get(index);
        long amount = Math.max(1, slot.shown().amount);
        Set<String> tried = new HashSet<>();
        for (DraftStack candidate : slot.candidates) {
            String token = PageDescriptor.token(candidate);
            if (token.isEmpty() || !tried.add(token)) continue;
            Long left = remaining.get(token);
            if (left == null || left < amount) continue;
            remaining.put(token, left - amount);
            if (cover(slots, index + 1, remaining, budget)) return true;
            remaining.put(token, left);
        }
        return false;
    }

    private static Map<String, Long> tokens(List<DraftStack> stacks) {
        Map<String, Long> tokens = new HashMap<>();
        if (stacks == null) return tokens;
        for (DraftStack stack : stacks) {
            if (stack == null || stack.kind != DraftStack.ITEM || stack.item == null) continue;
            tokens.merge(PatternSignature.itemToken(stack.item), (long) Math.max(1, stack.amount), Long::sum);
        }
        return tokens;
    }

    /** Same walk as above for the stacks AE2 hands out of a decoded pattern. */
    static Map<String, Long> tokens(IAEStack<?>[] stacks) {
        Map<String, Long> tokens = new HashMap<>();
        if (stacks == null) return tokens;
        for (IAEStack<?> stack : stacks) {
            if (stack == null) continue;
            String token = PatternPresence.tokenOf(stack);
            if (token.isEmpty() || !token.startsWith("i:")) continue;
            tokens.merge(token, Math.max(1L, stack.getStackSize()), Long::sum);
        }
        return tokens;
    }

    private static long[] mask(PageDescriptor page, PatternPresence.Catalog catalog) {
        int bits = page.inputs.size() + page.outputs.size();
        // Always the full wire width: the answer and the reader must agree on the length without knowing the page.
        long[] mask = new long[MAX_MASK_WORDS];
        int bit = 0;
        for (PageDescriptor.Slot slot : page.inputs) setIfCraftable(mask, bit++, slot, catalog);
        for (PageDescriptor.Slot slot : page.outputs) setIfCraftable(mask, bit++, slot, catalog);
        return mask;
    }

    private static void setIfCraftable(long[] mask, int bit, PageDescriptor.Slot slot,
        PatternPresence.Catalog catalog) {
        if (bit >= MAX_MASK_BITS) return;
        for (DraftStack candidate : slot.candidates) {
            if (candidate == null || candidate.isEmpty()) continue;
            if (catalog.canMake(PageDescriptor.token(candidate))) {
                int word = bit >>> 6;
                if (word < mask.length) mask[word] |= 1L << (bit & 63);
                return;
            }
        }
    }
}
