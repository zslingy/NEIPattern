package com.yg.neipattern.compat.proghatches.circuit;

import java.lang.reflect.Method;

import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.Loader;

/**
 * Programmable Hatches' programming circuit: an item that carries another item in its NBT.
 *
 * <p>
 * A GregTech recipe that keeps an input instead of consuming it (the "NC" badge) matches that item, and the machine has
 * to be told which one this run uses. The programming circuit is how that is written into a pattern: the pattern asks
 * for "a circuit meaning this mold" rather than for the mold itself, so a circuit provider can supply it while the real
 * mold stays where it is. Sandbox note: one circuit stands for exactly one wrapped stack, count included, and the
 * empty wrapper - no target at all - is the marker a machine clears its previous configuration with.
 * </p>
 *
 * <p>
 * All of this is reached reflectively so Programmable Hatches stays optional: the item is
 * {@code reobf.proghatches.item.ItemProgrammingCircuit} and its factory is a static {@code wrap(ItemStack, int)} that
 * builds the circuit with the wrapped stack's full NBT under {@code targetCircuit}.
 * </p>
 */
public final class ProgrammingCircuit {

    private static final String MOD_ID = "programmablehatches";
    private static final String CIRCUIT_CLASS = "reobf.proghatches.item.ItemProgrammingCircuit";

    private static volatile boolean lookedUp;
    private static Method factory;

    private ProgrammingCircuit() {}

    public static boolean isAvailable() {
        if (!Loader.isModLoaded(MOD_ID)) return false;
        lookup();
        return factory != null;
    }

    /** The circuit standing in for {@code target}; null when Programmable Hatches cannot build one. */
    public static ItemStack of(ItemStack target) {
        if (target == null || target.getItem() == null) return empty();
        return wrap(target, 1);
    }

    /** An empty circuit: a machine reads it as "clear the configuration of the previous run". */
    public static ItemStack empty() {
        return wrap(null, 1);
    }

    private static ItemStack wrap(ItemStack target, int count) {
        if (!isAvailable()) return null;
        try {
            Object result = factory.invoke(null, target, count);
            if (!(result instanceof ItemStack)) return null;
            ItemStack circuit = (ItemStack) result;
            return circuit.getItem() == null ? null : circuit;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    private static void lookup() {
        if (lookedUp) return;
        synchronized (ProgrammingCircuit.class) {
            if (lookedUp) return;
            try {
                factory = Class.forName(CIRCUIT_CLASS)
                    .getMethod("wrap", ItemStack.class, int.class);
            } catch (ReflectiveOperationException | LinkageError absent) {
                factory = null;
            }
            lookedUp = true;
        }
    }
}
