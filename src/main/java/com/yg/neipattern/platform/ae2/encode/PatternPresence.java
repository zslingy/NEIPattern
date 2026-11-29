package com.yg.neipattern.platform.ae2.encode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;

import com.google.common.collect.ImmutableList;
import com.yg.neipattern.platform.ae2.crafting.PatternCatalogCache;
import com.yg.neipattern.recipe.PatternSignature;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEStack;

/**
 * The network's crafting catalog, read once and kept for a moment for the recipe-page buttons.
 *
 * <p>
 * The patterns are read from AE2's own crafting catalog - the list every receiver publishes through {@code
 * ICraftingProvider} - rather than by walking receiver inventories. That catalog is exactly the set of patterns the
 * network can execute, it already holds decoded {@link ICraftingPatternDetails}, and it needs no knowledge of which
 * mod's machine a pattern happens to sit in: a new pattern provider is picked up the moment it publishes.
 * </p>
 *
 * <p>
 * The network's item storage is deliberately not scanned. A pattern lying in a drive or a cell is stored, not
 * installed, so it cannot craft anything and must not colour the button blue.
 * </p>
 *
 * <p>
 * One walk produces everything the buttons need: the fingerprint of every pattern (is this exact recipe installed?),
 * the set of things the network can produce (can this ingredient be made?), and the patterns grouped by what they
 * produce (which patterns could this page be asking about?). NEI redraws every frame, so this is cached until the
 * grid's
 * catalog reports a change.
 * </p>
 */
public final class PatternPresence {

    /** A backstop in case the catalog's own change counter misses something; publishing a pattern drops it at once. */
    private static final long TTL_TICKS = 40L;
    /** Refuse to walk an absurdly large catalog, which would stall the server thread. */
    private static final int MAX_PATTERNS = 20_000;

    private static final Map<UUID, Snapshot> SNAPSHOTS = new HashMap<>();

    private PatternPresence() {}

    /** The catalog as the caller's network currently publishes it; empty when there is no network to read. */
    public static Catalog catalog(EntityPlayerMP player) {
        if (player == null) return Catalog.EMPTY;
        IGrid grid = EncodeNetworks.grid(player);
        if (grid == null) return Catalog.EMPTY;
        return snapshot(player, grid);
    }

    /** Drops the cached copy: called after this player's own encode may have added a pattern. */
    public static void invalidate(EntityPlayer player) {
        if (player != null) SNAPSHOTS.remove(player.getUniqueID());
    }

    public static void forget(EntityPlayer player) {
        invalidate(player);
    }

    public static void clear() {
        SNAPSHOTS.clear();
    }

    private static Catalog snapshot(EntityPlayerMP player, IGrid grid) {
        UUID id = player.getUniqueID();
        long now = player.worldObj == null ? 0L : player.worldObj.getTotalWorldTime();
        long revision = revision(grid);
        Snapshot cached = SNAPSHOTS.get(id);
        if (cached != null && cached.grid == grid && cached.revision == revision && now - cached.builtAt < TTL_TICKS)
            return cached.catalog;
        Catalog catalog = scan(grid);
        SNAPSHOTS.put(id, new Snapshot(grid, revision, now, catalog));
        return catalog;
    }

    /**
     * Every pattern the grid can currently execute, indexed three ways.
     *
     * <p>
     * {@code getCraftingMultiPatterns()} hands out the catalog snapshot AE2 keeps for its own crafting planner, so this
     * costs one map walk and no pattern decoding: an object per pattern is already there. The map is keyed by output
     * and a single output can be produced by several patterns, so every list is walked in full.
     * </p>
     */
    private static Catalog scan(IGrid grid) {
        Catalog catalog = new Catalog();
        ICraftingGrid crafting;
        try {
            crafting = grid.getCache(ICraftingGrid.class);
        } catch (RuntimeException | LinkageError unavailable) {
            return catalog;
        }
        if (crafting == null) return catalog;
        Map<IAEStack<?>, ImmutableList<ICraftingPatternDetails>> patterns;
        try {
            patterns = crafting.getCraftingMultiPatterns();
        } catch (RuntimeException | LinkageError rebuilding) {
            // The grid can be in the middle of a rebuild; an empty hint is the correct answer for that frame.
            return catalog;
        }
        if (patterns == null) return catalog;
        int seen = 0;
        for (Map.Entry<IAEStack<?>, ImmutableList<ICraftingPatternDetails>> entry : patterns.entrySet()) {
            String output = tokenOf(entry.getKey());
            if (!output.isEmpty()) catalog.craftable.add(output);
            ImmutableList<ICraftingPatternDetails> list = entry.getValue();
            if (list == null) continue;
            List<ICraftingPatternDetails> bucket = catalog.byOutput.get(output);
            for (ICraftingPatternDetails details : list) {
                if (++seen > MAX_PATTERNS) return catalog;
                long signature = signatureOf(details);
                if (signature != PatternSignature.NONE) {
                    catalog.signatures.add(signature);
                    if (bucket == null) {
                        bucket = new ArrayList<>();
                        catalog.byOutput.put(output, bucket);
                    }
                    bucket.add(details);
                }
            }
        }
        // Groups never change after the walk; freezing them keeps readers honest without a copy per query.
        for (Map.Entry<String, List<ICraftingPatternDetails>> entry : catalog.byOutput.entrySet()) {
            entry.setValue(Collections.unmodifiableList(entry.getValue()));
        }
        return catalog;
    }

    /** The token AE2's catalog key maps to; the same identity the signature and the buttons compare with. */
    static String tokenOf(IAEStack<?> stack) {
        if (stack == null) return "";
        try {
            if (!(stack instanceof appeng.api.storage.data.IAEItemStack)) {
                if (stack instanceof appeng.api.storage.data.IAEFluidStack) {
                    return PatternSignature.fluidToken(((appeng.api.storage.data.IAEFluidStack) stack).getFluidStack());
                }
                return "";
            }
            net.minecraft.item.ItemStack item = ((appeng.api.storage.data.IAEItemStack) stack).getItemStack();
            return item == null ? "" : PatternSignature.itemToken(item);
        } catch (RuntimeException | LinkageError broken) {
            return "";
        }
    }

    private static long signatureOf(ICraftingPatternDetails details) {
        if (details == null) return PatternSignature.NONE;
        try {
            return PatternSignature.ofPattern(details);
        } catch (RuntimeException | LinkageError broken) {
            return PatternSignature.NONE;
        }
    }

    /** The grid's own change counter, or -1 when the cache is absent and only the timer can expire a snapshot. */
    private static long revision(IGrid grid) {
        try {
            PatternCatalogCache cache = grid.getCache(PatternCatalogCache.class);
            return cache == null ? -1L : cache.revision();
        } catch (RuntimeException | LinkageError unavailable) {
            return -1L;
        }
    }

    /** One readable view of the catalog: installed recipes, producible items, and patterns by what they produce. */
    public static final class Catalog {

        static final Catalog EMPTY = new Catalog();

        final Set<Long> signatures = new HashSet<>();
        final Set<String> craftable = new HashSet<>();
        final Map<String, List<ICraftingPatternDetails>> byOutput = new HashMap<>();

        public boolean holds(long signature) {
            return signature != PatternSignature.NONE && signatures.contains(signature);
        }

        /** True when some pattern in the network produces this ingredient. */
        public boolean canMake(String token) {
            return token != null && !token.isEmpty() && craftable.contains(token);
        }

        public List<ICraftingPatternDetails> producing(String token) {
            List<ICraftingPatternDetails> list = byOutput.get(token);
            return list == null ? Collections.emptyList() : list;
        }

        public boolean isEmpty() {
            return signatures.isEmpty();
        }
    }

    private static final class Snapshot {

        final IGrid grid;
        final long revision;
        final long builtAt;
        final Catalog catalog;

        Snapshot(IGrid grid, long revision, long builtAt, Catalog catalog) {
            this.grid = grid;
            this.revision = revision;
            this.builtAt = builtAt;
            this.catalog = catalog;
        }
    }
}
