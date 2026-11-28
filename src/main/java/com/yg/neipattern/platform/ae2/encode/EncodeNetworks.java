package com.yg.neipattern.platform.ae2.encode;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import appeng.api.AEApi;
import appeng.api.features.IWirelessTermHandler;
import appeng.api.features.IWirelessTermRegistry;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.PlayerSource;
import appeng.container.AEBaseContainer;
import appeng.helpers.WirelessTerminalGuiObject;

/**
 * Finds the ME network a recipe-page request may use.
 *
 * <p>
 * Two sources are tried in order: an open AE container, then any wireless terminal carried in the player's inventory.
 * The second one is what makes encoding work while the terminal window is closed — it resolves the bound network from
 * the terminal's encryption key, exactly like opening the terminal would, and only accepts it when AE2 itself says the
 * player is in range. Nothing here changes a stack.
 * </p>
 */
public final class EncodeNetworks {

    /** {@code baubles.api.BaublesApi#getBaubles(EntityPlayer)}, resolved on first use; null when Baubles is absent. */
    private static Method ACCESSORIES_GETTER;
    private static boolean accessoriesResolved;

    private EncodeNetworks() {}

    public static final class Access {

        /** May be null: encoding into the inventory needs no network at all. */
        public final IGrid grid;
        public final BaseActionSource source;
        /** True when the network came from a carried wireless terminal instead of an open container. */
        public final boolean wireless;

        private Access(IGrid grid, BaseActionSource source, boolean wireless) {
            this.grid = grid;
            this.source = source;
            this.wireless = wireless;
        }
    }

    public static Access of(EntityPlayerMP player) {
        if (player == null) return new Access(null, null, false);
        Access container = fromContainer(player);
        if (container != null) return container;
        Access wireless = fromWirelessTerminal(player);
        if (wireless != null) return wireless;
        return new Access(null, new PlayerSource(player, (IActionHost) null), false);
    }

    public static IGrid grid(EntityPlayerMP player) {
        return of(player).grid;
    }

    private static Access fromContainer(EntityPlayerMP player) {
        if (!(player.openContainer instanceof AEBaseContainer)) return null;
        IActionHost host;
        try {
            Object target = ((AEBaseContainer) player.openContainer).getTarget();
            if (!(target instanceof IActionHost)) return null;
            host = (IActionHost) target;
        } catch (RuntimeException unavailable) {
            return null;
        }
        IGrid grid = grid(host);
        return grid == null ? null : new Access(grid, new PlayerSource(player, host), false);
    }

    /**
     * Scans every place a terminal can be carried. An unbound or unpowered terminal is skipped rather than failing the
     * whole lookup, so a second, working terminal further down the inventory is still found.
     */
    private static Access fromWirelessTerminal(EntityPlayerMP player) {
        IWirelessTermRegistry registry;
        try {
            registry = AEApi.instance()
                .registries()
                .wireless();
        } catch (RuntimeException | LinkageError unavailable) {
            return null;
        }
        if (registry == null || player.worldObj == null) return null;
        for (IInventory inventory : carriers(player)) {
            Access access = fromInventory(player, registry, inventory);
            if (access != null) return access;
        }
        return null;
    }

    private static Access fromInventory(EntityPlayerMP player, IWirelessTermRegistry registry, IInventory inventory) {
        if (inventory == null) return null;
        int size;
        try {
            size = inventory.getSizeInventory();
        } catch (RuntimeException unavailable) {
            return null;
        }
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack == null) continue;
            Access access = fromWirelessTerminal(player, registry, stack);
            if (access != null) return access;
        }
        return null;
    }

    /** The player's own inventory plus the Baubles accessory slots, which AE2's terminal is usually worn in. */
    private static List<IInventory> carriers(EntityPlayerMP player) {
        List<IInventory> carriers = new ArrayList<>(2);
        if (player.inventory != null) carriers.add(player.inventory);
        IInventory accessories = accessories(player);
        if (accessories != null && accessories != player.inventory) carriers.add(accessories);
        return carriers;
    }

    private static Access fromWirelessTerminal(EntityPlayerMP player, IWirelessTermRegistry registry, ItemStack stack) {
        IWirelessTermHandler handler;
        try {
            handler = registry.getWirelessTerminalHandler(stack);
        } catch (RuntimeException | LinkageError unusable) {
            return null;
        }
        if (handler == null) return null;
        String key;
        try {
            key = handler.getEncryptionKey(stack);
        } catch (RuntimeException broken) {
            return null;
        }
        if (key == null || key.isEmpty()) return null;
        try {
            if (!handler.hasPower(player, 0.5, stack)) return null;
            WirelessTerminalGuiObject terminal = new WirelessTerminalGuiObject(
                handler,
                stack,
                player,
                player.worldObj,
                0,
                0,
                0);
            IGrid grid = terminal.getGrid();
            if (grid == null) return null;
            // AE2's own distance test: out of range means the terminal could not open this network either.
            if (!terminal.rangeCheck()) return null;
            return new Access(grid, new PlayerSource(player, terminal), true);
        } catch (RuntimeException | LinkageError unreachable) {
            return null;
        }
    }

    /**
     * The Baubles accessory inventory, looked up once through reflection.
     *
     * <p>
     * Baubles is not a dependency of this mod, but AE2's wireless terminal is a ring and is very often worn rather than
     * carried. The API is therefore resolved by name; a missing Baubles simply means "no accessory slots".
     * </p>
     */
    private static IInventory accessories(EntityPlayer player) {
        Method getter = accessoriesGetter();
        if (getter == null) return null;
        try {
            Object inventory = getter.invoke(null, player);
            return inventory instanceof IInventory ? (IInventory) inventory : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    private static Method accessoriesGetter() {
        if (accessoriesResolved) return ACCESSORIES_GETTER;
        accessoriesResolved = true;
        try {
            Class<?> api = Class.forName("baubles.api.BaublesApi");
            for (Method candidate : api.getMethods()) {
                if (!"getBaubles".equals(candidate.getName())) continue;
                Class<?>[] parameters = candidate.getParameterTypes();
                if (parameters.length == 1 && parameters[0].isAssignableFrom(EntityPlayer.class)) {
                    ACCESSORIES_GETTER = candidate;
                    break;
                }
            }
        } catch (ClassNotFoundException | LinkageError absent) {
            ACCESSORIES_GETTER = null;
        }
        return ACCESSORIES_GETTER;
    }

    private static IGrid grid(IActionHost host) {
        if (host == null) return null;
        try {
            IGridNode node = host.getActionableNode();
            return node == null || !node.isActive() ? null : node.getGrid();
        } catch (RuntimeException offline) {
            return null;
        }
    }
}
