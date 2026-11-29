package com.yg.neipattern.recipe;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;

/**
 * Content fingerprint of a recipe or of an encoded pattern.
 *
 * <p>
 * Both sides of the presence check must agree exactly, so this is the only place that decides what "the same pattern"
 * means: the item identity (registry name, damage, full NBT) and the total amount of each item. Equal items are
 * counted together because AE2 condenses a stored pattern when it reads it: a recipe that lists the same item in two
 * slots would otherwise fingerprint differently from the pattern written out of it.
 * </p>
 *
 * <p>
 * Fluids are left out on both sides. A recipe page keeps them apart from items, while a stored pattern hands them back
 * as fluid stacks, so there is no single form both sides could compare; two recipes that differ only in fluids are
 * therefore treated as the same pattern by the hint. Slot order is dropped for the same reason: NEI reads a page in its
 * own order. {@link #NONE} is never a real signature.
 * </p>
 */
public final class PatternSignature {

    public static final long NONE = 0L;

    private PatternSignature() {}

    public static long ofRecipe(EncodeRecipe recipe) {
        if (recipe == null) return NONE;
        return digest(items(recipe.inputs), items(recipe.outputs));
    }

    /** The same fingerprint from two resolved slot lists, for the server's policy-rewritten page. */
    public static long ofStacks(List<DraftStack> inputs, List<DraftStack> outputs) {
        return digest(items(inputs), items(outputs));
    }

    /** Fingerprint of a stored pattern, read the way AE2 hands it out: condensed, fluids as their own stacks. */
    public static long ofPattern(ICraftingPatternDetails details) {
        if (details == null) return NONE;
        return digest(items(details.getCondensedAEInputs()), items(details.getCondensedAEOutputs()));
    }

    private static Map<String, Long> items(List<DraftStack> stacks) {
        Map<String, Long> tokens = new HashMap<>();
        if (stacks == null) return tokens;
        for (DraftStack stack : stacks) {
            if (stack == null || stack.kind != DraftStack.ITEM || stack.item == null) continue;
            tokens.merge(itemToken(stack.item), (long) Math.max(1, stack.amount), Long::sum);
        }
        return tokens;
    }

    private static Map<String, Long> items(IAEStack<?>[] stacks) {
        Map<String, Long> tokens = new HashMap<>();
        if (stacks == null) return tokens;
        for (IAEStack<?> stack : stacks) {
            if (!(stack instanceof IAEItemStack)) continue;
            ItemStack item = ((IAEItemStack) stack).getItemStack();
            if (item == null || item.getItem() == null) continue;
            tokens.merge(itemToken(item), Math.max(1L, stack.getStackSize()), Long::sum);
        }
        return tokens;
    }

    /** Item identity as this class compares it: registry name, damage and the full NBT hash. */
    public static String itemToken(ItemStack stack) {
        Item item = stack.getItem();
        Object name;
        try {
            name = Item.itemRegistry.getNameForObject(item);
        } catch (RuntimeException unregistered) {
            name = null;
        }
        NBTTagCompound tag = stack.stackTagCompound;
        int nbt = tag == null ? 0 : tag.hashCode();
        return "i:" + name + ':' + stack.getItemDamage() + '#' + Integer.toHexString(nbt);
    }

    /** Fluid identity; only the comparison helpers use it, the fingerprint itself stays item-only. */
    public static String fluidToken(net.minecraftforge.fluids.FluidStack stack) {
        if (stack == null) return "f:null";
        String name = net.minecraftforge.fluids.FluidRegistry.getFluidName(stack.getFluid());
        return "f:" + name;
    }

    private static long digest(Map<String, Long> inputs, Map<String, Long> outputs) {
        if (inputs.isEmpty() && outputs.isEmpty()) return NONE;
        StringBuilder text = new StringBuilder(160);
        append(text, inputs);
        text.append('\u0002');
        append(text, outputs);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(
                    text.toString()
                        .getBytes(StandardCharsets.UTF_8));
            long value = 0L;
            for (int index = 0; index < 8; index++) value = (value << 8) | (hash[index] & 0xFFL);
            return value == NONE ? 1L : value;
        } catch (NoSuchAlgorithmException unavailable) {
            return text.toString()
                .hashCode() & 0xFFFFFFFFL;
        }
    }

    private static void append(StringBuilder text, Map<String, Long> tokens) {
        List<String> keys = new ArrayList<>(tokens.keySet());
        Collections.sort(keys);
        for (String key : keys) text.append(key)
            .append('x')
            .append(tokens.get(key))
            .append('\u0001');
    }
}
