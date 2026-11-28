package com.yg.neipattern.recipe;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import appeng.api.storage.data.IAEItemStack;

/**
 * Content fingerprint of a recipe or of an encoded pattern.
 *
 * <p>
 * Both sides of the presence check must agree exactly, so this is the only place that decides what "the same
 * pattern" means: the item identity (registry name, damage, full NBT), the amount, and nothing else. Fluids are left
 * out because AE2's {@code ICraftingPatternDetails} only exposes item stacks; a recipe that differs only in fluids is
 * therefore treated as the same pattern by the hint.
 * </p>
 *
 * <p>
 * The slot order is dropped on purpose. NEI reads a page in its own order and AE2 stores a pattern in slot order, so
 * keeping it would silently hide patterns that do exist. {@link #NONE} is never a real signature.
 * </p>
 */
public final class PatternSignature {

    public static final long NONE = 0L;

    private PatternSignature() {}

    public static long ofRecipe(EncodeRecipe recipe) {
        if (recipe == null) return NONE;
        List<String> inputs = new ArrayList<>();
        for (DraftStack stack : recipe.inputs) add(inputs, stack);
        List<String> outputs = new ArrayList<>();
        for (DraftStack stack : recipe.outputs) add(outputs, stack);
        return digest(inputs, outputs);
    }

    public static long ofPattern(IAEItemStack[] inputs, IAEItemStack[] outputs) {
        List<String> in = new ArrayList<>();
        if (inputs != null) for (IAEItemStack stack : inputs) add(in, stack);
        List<String> out = new ArrayList<>();
        if (outputs != null) for (IAEItemStack stack : outputs) add(out, stack);
        return digest(in, out);
    }

    private static void add(List<String> tokens, DraftStack stack) {
        if (stack == null || stack.kind != DraftStack.ITEM || stack.item == null) return;
        tokens.add(token(stack.item, stack.amount));
    }

    private static void add(List<String> tokens, IAEItemStack stack) {
        if (stack == null) return;
        ItemStack item = stack.getItemStack();
        if (item == null || item.getItem() == null) return;
        long amount = stack.getStackSize();
        tokens.add(token(item, (int) Math.max(1L, Math.min(amount, Integer.MAX_VALUE))));
    }

    private static String token(ItemStack stack, int amount) {
        Item item = stack.getItem();
        Object name;
        try {
            name = Item.itemRegistry.getNameForObject(item);
        } catch (RuntimeException unregistered) {
            name = null;
        }
        NBTTagCompound tag = stack.stackTagCompound;
        int nbt = tag == null ? 0 : tag.hashCode();
        return "i:" + name + ':' + stack.getItemDamage() + 'x' + amount + '#' + Integer.toHexString(nbt);
    }

    private static long digest(List<String> inputs, List<String> outputs) {
        if (inputs.isEmpty() && outputs.isEmpty()) return NONE;
        Collections.sort(inputs);
        Collections.sort(outputs);
        StringBuilder text = new StringBuilder(160);
        for (String token : inputs) text.append(token)
            .append('\u0001');
        text.append('\u0002');
        for (String token : outputs) text.append(token)
            .append('\u0001');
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
}
