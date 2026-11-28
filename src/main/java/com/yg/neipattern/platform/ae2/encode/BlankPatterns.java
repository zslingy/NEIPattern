package com.yg.neipattern.platform.ae2.encode;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.parts.IPatternTerminal;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEItemStack;
import appeng.container.implementations.ContainerPatternTerm;

/**
 * Finds the blank pattern one encode will spend, in the order a pattern terminal itself would: the open terminal's
 * blank slot, then the player's inventory, then the ME network.
 *
 * <p>
 * The search never removes anything. The chosen slot is only decremented after AE2 has actually produced an encoded
 * pattern, so a failed encode cannot eat a blank.
 * </p>
 */
public final class BlankPatterns {

    private BlankPatterns() {}

    /** One available blank pattern and where it lives; no field is changed until {@link #spend}. */
    public static final class Source {

        /** The blank to place in the terminal, or null when the network will supply it during the encode. */
        public final ItemStack blank;
        private final IInventory inventory;
        private final int slot;

        private Source(ItemStack blank, IInventory inventory, int slot) {
            this.blank = blank;
            this.inventory = inventory;
            this.slot = slot;
        }

        public boolean fromNetwork() {
            return blank == null;
        }

        /** Removes the reserved blank from its slot; only called after a successful encode. */
        public void spend() {
            if (inventory == null || slot < 0) return;
            ItemStack current = inventory.getStackInSlot(slot);
            if (current == null || !IPatternTerminal.isBlankPattern(current)) return;
            current.stackSize--;
            if (current.stackSize <= 0) inventory.setInventorySlotContents(slot, null);
            inventory.markDirty();
        }
    }

    public static Source find(EntityPlayerMP player, IGrid grid, BaseActionSource actionSource) {
        Source terminal = fromTerminal(player);
        if (terminal != null) return terminal;
        Source inventory = fromInventory(player);
        if (inventory != null) return inventory;
        return fromNetwork(grid, actionSource);
    }

    private static Source fromTerminal(EntityPlayerMP player) {
        if (!(player.openContainer instanceof ContainerPatternTerm)) return null;
        try {
            IPatternTerminal terminal = ((ContainerPatternTerm) player.openContainer).getPatternTerminal();
            if (terminal == null) return null;
            IInventory inventory = terminal.getInventoryByName(StorageName.CRAFTING_PATTERN.getName());
            if (inventory == null) return null;
            ItemStack blank = inventory.getStackInSlot(StubPatternTerminal.BLANK_SLOT);
            return IPatternTerminal.isBlankPattern(blank)
                ? new Source(copy(blank), inventory, StubPatternTerminal.BLANK_SLOT)
                : null;
        } catch (RuntimeException offline) {
            return null;
        }
    }

    private static Source fromInventory(EntityPlayerMP player) {
        for (int slot = 0; slot < player.inventory.getSizeInventory(); slot++) {
            ItemStack stack = player.inventory.getStackInSlot(slot);
            if (IPatternTerminal.isBlankPattern(stack)) return new Source(copy(stack), player.inventory, slot);
        }
        return null;
    }

    /** The network is only usable when its item monitor would really give a blank pattern up right now. */
    private static Source fromNetwork(IGrid grid, BaseActionSource actionSource) {
        IMEMonitor<IAEItemStack> monitor = monitor(grid);
        if (monitor == null) return null;
        try {
            IAEItemStack simulated = monitor
                .extractItems(IPatternTerminal.createBlankPattern(), Actionable.SIMULATE, actionSource);
            if (simulated == null || simulated.getStackSize() <= 0) return null;
        } catch (RuntimeException unusable) {
            return null;
        }
        return new Source(null, null, -1);
    }

    public static IMEMonitor<IAEItemStack> monitor(IGrid grid) {
        if (grid == null) return null;
        try {
            IStorageGrid storage = grid.getCache(IStorageGrid.class);
            return storage == null ? null : storage.getItemInventory();
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private static ItemStack copy(ItemStack stack) {
        ItemStack copy = stack.copy();
        copy.stackSize = 1;
        return copy;
    }
}
