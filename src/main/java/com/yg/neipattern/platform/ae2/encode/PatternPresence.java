package com.yg.neipattern.platform.ae2.encode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.yg.neipattern.recipe.PatternSignature;

import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;

/**
 * Answers "does this network already hold a pattern for that recipe?" for the button colour.
 *
 * <p>
 * The whole network is scanned once and kept for a short while: a recipe page asks for a handful of signatures at a
 * time and NEI redraws every frame, so scanning per frame would be far too expensive. The snapshot is dropped when the
 * network changes, when the player encodes something, and on logout.
 * </p>
 */
public final class PatternPresence {

    /** One scan per two seconds is enough for a hint; encoding invalidates it explicitly. */
    private static final long TTL_TICKS = 40L;
    /** Refuse to walk an absurdly large network, which would stall the server thread. */
    private static final int MAX_PATTERNS = 20_000;

    private static final Map<UUID, Snapshot> SNAPSHOTS = new HashMap<>();

    private PatternPresence() {}

    public static boolean[] check(EntityPlayerMP player, long[] signatures) {
        int size = signatures == null ? 0 : signatures.length;
        boolean[] present = new boolean[size];
        if (size == 0 || player == null) return present;
        IGrid grid = EncodeNetworks.grid(player);
        if (grid == null) return present;
        Set<Long> known = snapshot(player, grid);
        if (known.isEmpty()) return present;
        for (int index = 0; index < size; index++) present[index] = known.contains(signatures[index]);
        return present;
    }

    /** Drops the cached scan: called after this player's own encode may have added a pattern. */
    public static void invalidate(EntityPlayer player) {
        if (player != null) SNAPSHOTS.remove(player.getUniqueID());
    }

    public static void forget(EntityPlayer player) {
        invalidate(player);
    }

    public static void clear() {
        SNAPSHOTS.clear();
    }

    private static Set<Long> snapshot(EntityPlayerMP player, IGrid grid) {
        UUID id = player.getUniqueID();
        long now = player.worldObj == null ? 0L : player.worldObj.getTotalWorldTime();
        Snapshot cached = SNAPSHOTS.get(id);
        if (cached != null && cached.grid == grid && now - cached.builtAt < TTL_TICKS) return cached.signatures;
        Set<Long> signatures = scan(player.worldObj, grid);
        SNAPSHOTS.put(id, new Snapshot(grid, now, signatures));
        return signatures;
    }

    private static Set<Long> scan(World world, IGrid grid) {
        Set<Long> signatures = new HashSet<>();
        IMEMonitor<IAEItemStack> monitor = BlankPatterns.monitor(grid);
        if (monitor == null) return signatures;
        try {
            IItemList<IAEItemStack> stored = monitor.getStorageList();
            if (stored == null) return signatures;
            int seen = 0;
            for (IAEItemStack entry : stored) {
                if (entry == null) continue;
                if (++seen > MAX_PATTERNS) break;
                long signature = signatureOf(world, entry.getItemStack());
                if (signature != PatternSignature.NONE) signatures.add(signature);
            }
        } catch (RuntimeException | LinkageError unreadable) {
            // A network that is being rebuilt can throw here; an empty hint is the correct answer for that frame.
        }
        return signatures;
    }

    private static long signatureOf(World world, ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ICraftingPatternItem)) return PatternSignature.NONE;
        try {
            ICraftingPatternDetails details = ((ICraftingPatternItem) stack.getItem()).getPatternForItem(stack, world);
            if (details == null) return PatternSignature.NONE;
            return PatternSignature.ofPattern(details.getInputs(), details.getOutputs());
        } catch (RuntimeException | LinkageError broken) {
            return PatternSignature.NONE;
        }
    }

    private static final class Snapshot {

        final IGrid grid;
        final long builtAt;
        final Set<Long> signatures;

        Snapshot(IGrid grid, long builtAt, Set<Long> signatures) {
            this.grid = grid;
            this.builtAt = builtAt;
            this.signatures = signatures;
        }
    }
}
