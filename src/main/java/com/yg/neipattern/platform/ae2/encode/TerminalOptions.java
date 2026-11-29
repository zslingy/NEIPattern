package com.yg.neipattern.platform.ae2.encode;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import appeng.api.parts.IPatternTerminal;
import appeng.container.implementations.ContainerPatternTerm;

/**
 * The two switches a pattern terminal carries, read from and written to whichever terminal the player has.
 *
 * <p>
 * An open terminal is the authority: its values are synchronised to both sides, so reading them is enough and writing
 * one goes through the terminal's own sync handler, which makes the terminal's own buttons move as well. When no
 * terminal window is open, a wireless pattern terminal item keeps the same two flags in its NBT - that is what ABF
 * reads when the terminal is opened later - so a recipe page can still follow what the player set. With neither
 * present there is nothing to follow, and the caller falls back to its own remembered values.
 * </p>
 */
public final class TerminalOptions {

    public static final byte SUBSTITUTION = 0, BE_SUBSTITUTION = 1;

    /** NBT compounds a wireless pattern terminal keeps its pattern state in. */
    private static final String[] PREFIXES = { "pattern", "pattern_ex" };
    private static final String SUBSTITUTE = "substitute", BE_SUBSTITUTE = "beSubstitute";

    private TerminalOptions() {}

    /** What the switches are set to, and whether a terminal answered at all. */
    public static final class Values {

        public static final Values UNKNOWN = new Values(false, false, false);

        public final boolean substitution, beSubstitution;
        public final boolean fromTerminal;

        public Values(boolean substitution, boolean beSubstitution, boolean fromTerminal) {
            this.substitution = substitution;
            this.beSubstitution = beSubstitution;
            this.fromTerminal = fromTerminal;
        }
    }

    public static Values read(EntityPlayer player) {
        if (player == null) return Values.UNKNOWN;
        ContainerPatternTerm open = openTerminal(player);
        if (open != null) {
            try {
                return new Values(open.substituteSync.get(), open.beSubstituteSync.get(), true);
            } catch (RuntimeException | LinkageError unreadable) {
                // Fall through to the carried item; an unreadable sync handler must not decide the switches.
            }
        }
        ItemStack wireless = carried(player);
        if (wireless != null)
            return new Values(readFlag(wireless, SUBSTITUTION), readFlag(wireless, BE_SUBSTITUTION), true);
        return Values.UNKNOWN;
    }

    /** True when a terminal is available to follow, whether open or carried. */
    public static boolean available(EntityPlayer player) {
        return read(player).fromTerminal;
    }

    /**
     * Applies one switch on the server: the open terminal if there is one, otherwise the carried item.
     *
     * <p>
     * The open terminal's sync handler is written as well as the terminal itself, so the terminal's own button shows
     * the
     * new state immediately instead of on its next reopen.
     * </p>
     */
    public static void set(EntityPlayerMP player, byte which, boolean value) {
        if (player == null) return;
        ContainerPatternTerm open = openTerminal(player);
        if (open != null) {
            IPatternTerminal terminal = open.getPatternTerminal();
            if (terminal != null) {
                try {
                    if (which == SUBSTITUTION) {
                        terminal.setSubstitution(value);
                        open.substituteSync.set(value);
                    } else {
                        terminal.setCanBeSubstitution(value);
                        open.beSubstituteSync.set(value);
                    }
                    terminal.saveChanges();
                    return;
                } catch (RuntimeException | LinkageError unwritable) {
                    // A terminal that refuses the write is no better than no terminal; try the carried item below.
                }
            }
        }
        ItemStack wireless = carried(player);
        if (wireless == null) return;
        writeFlag(wireless, which, value);
        IInventory inventory = player.inventory;
        inventory.markDirty();
        player.inventoryContainer.detectAndSendChanges();
    }

    private static ContainerPatternTerm openTerminal(EntityPlayer player) {
        return player.openContainer instanceof ContainerPatternTerm ? (ContainerPatternTerm) player.openContainer
            : null;
    }

    /** The first wireless pattern terminal in the player's inventory, or null. */
    public static ItemStack carried(EntityPlayer player) {
        if (player == null || player.inventory == null) return null;
        IInventory inventory = player.inventory;
        for (int slot = 0; slot < inventory.getSizeInventory(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (isWirelessPatternTerminal(stack)) return stack;
        }
        return null;
    }

    /**
     * Whether this item is a wireless pattern terminal.
     *
     * <p>
     * The two implementations in this pack are recognised by their class name: AE2FC's item and any item that builds
     * AE2's own wireless pattern terminal object. Class names are stable across the mods' versions, item registry names
     * are not.
     * </p>
     */
    public static boolean isWirelessPatternTerminal(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        String name = stack.getItem()
            .getClass()
            .getName();
        return name.contains("WirelessPatternTerminal");
    }

    public static boolean readFlag(ItemStack stack, byte which) {
        NBTTagCompound root = stack == null ? null : stack.getTagCompound();
        if (root == null) return false;
        String key = which == SUBSTITUTION ? SUBSTITUTE : BE_SUBSTITUTE;
        for (String prefix : PREFIXES) {
            if (!root.hasKey(prefix)) continue;
            return root.getCompoundTag(prefix)
                .getBoolean(key);
        }
        return false;
    }

    public static void writeFlag(ItemStack stack, byte which, boolean value) {
        if (stack == null) return;
        NBTTagCompound root = stack.getTagCompound();
        if (root == null) {
            root = new NBTTagCompound();
            stack.setTagCompound(root);
        }
        String key = which == SUBSTITUTION ? SUBSTITUTE : BE_SUBSTITUTE;
        boolean written = false;
        for (String prefix : PREFIXES) {
            if (!root.hasKey(prefix)) continue;
            NBTTagCompound state = root.getCompoundTag(prefix);
            state.setBoolean(key, value);
            root.setTag(prefix, state);
            written = true;
        }
        if (written) return;
        // A terminal that has never been opened has no state compound yet; the default one is what ABF reads.
        NBTTagCompound state = new NBTTagCompound();
        state.setBoolean(key, value);
        root.setTag(PREFIXES[0], state);
    }
}
