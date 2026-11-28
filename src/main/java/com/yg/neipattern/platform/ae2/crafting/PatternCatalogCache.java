package com.yg.neipattern.platform.ae2.crafting;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridCache;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridStorage;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingPostPatternChangeListener;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.crafting.ICraftingWatcherHost;
import appeng.api.networking.events.MENetworkEventSubscribe;
import appeng.api.networking.events.MENetworkPostCacheConstruction;
import appeng.me.cache.CraftingGridCache;

/**
 * A monotonic counter of changes to this grid's crafting catalog: a published pattern, a provider joining or leaving,
 * or a network split/join. The upload window reads it to follow the network live instead of waiting for its force
 * timer, which is what the source mod's own tracking cache is consulted for.
 *
 * <p>
 * Only the revision is kept here. The source mod's cache also owns planner snapshots, live crafting services and
 * substitution indexes; those belong to its crafting CPU and are not needed to know that something changed.
 */
public final class PatternCatalogCache implements IGridCache {

    private final IGrid grid;
    private final ICraftingPostPatternChangeListener patternsPublished = this::changed;
    private volatile long revision;
    /** Set once AE2's crafting cache accepted the listener; retried from the tick until then. */
    private boolean listening;

    public PatternCatalogCache(IGrid grid) {
        this.grid = grid;
    }

    public long revision() {
        return revision;
    }

    private void changed() {
        revision++;
    }

    /**
     * AE2 owns pattern publication, so the listener is added to its crafting cache. The cache instances exist before
     * this event, which is why it is a safe place to reach for one.
     */
    @MENetworkEventSubscribe
    public void afterCacheConstruction(MENetworkPostCacheConstruction event) {
        listen();
    }

    @Override
    public void onUpdateTick() {
        listen();
    }

    private void listen() {
        if (listening) return;
        if (grid.getCache(ICraftingGrid.class) instanceof CraftingGridCache crafting) {
            crafting.addPostPatternChangeListeners(patternsPublished);
            listening = true;
        }
    }

    @Override
    public void addNode(IGridNode node, IGridHost machine) {
        if (affectsCatalog(machine)) changed();
    }

    @Override
    public void removeNode(IGridNode node, IGridHost machine) {
        if (affectsCatalog(machine)) changed();
    }

    /** Only hosts that advertise or watch craftable items can change what the upload window would suggest. */
    private static boolean affectsCatalog(IGridHost machine) {
        return machine instanceof ICraftingProvider || machine instanceof ICraftingWatcherHost;
    }

    @Override
    public void onSplit(IGridStorage storage) {
        changed();
    }

    @Override
    public void onJoin(IGridStorage storage) {
        changed();
    }

    @Override
    public void populateGridStorage(IGridStorage storage) {
        // The counter describes the current network only, so nothing is persisted.
    }
}
