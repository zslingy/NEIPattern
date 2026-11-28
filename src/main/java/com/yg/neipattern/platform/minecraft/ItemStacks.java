package com.yg.neipattern.platform.minecraft;

import net.minecraft.item.ItemStack;

/** Null-safe ItemStack helpers shared by the upload window and its tooltips. */
public final class ItemStacks {

    private ItemStacks() {}

    @SafeVarargs
    public static java.util.List<ItemStack> listOf(ItemStack... stacks) {
        return java.util.Collections.unmodifiableList(new java.util.ArrayList<>(java.util.Arrays.asList(stacks)));
    }

    public static ItemStack copy(ItemStack stack) {
        return isEmpty(stack) ? null : stack.copy();
    }

    public static int count(ItemStack stack) {
        return isEmpty(stack) ? 0 : stack.stackSize;
    }

    public static ItemStack copyWithCount(ItemStack stack, int count) {
        if (isEmpty(stack) || count <= 0) return null;
        ItemStack copy = stack.copy();
        copy.stackSize = count;
        return copy;
    }

    public static void shrink(ItemStack stack, int count) {
        if (stack != null) stack.stackSize = Math.max(0, stack.stackSize - count);
    }

    public static boolean isEmpty(ItemStack stack) {
        return stack == null || stack.stackSize <= 0 || stack.getItem() == null;
    }

    public static boolean isSameItem(ItemStack left, ItemStack right) {
        return !isEmpty(left) && !isEmpty(right) && left.getItem() == right.getItem();
    }

    public static boolean isSameItemSameComponents(ItemStack left, ItemStack right) {
        return isSameItem(left, right) && left.getItemDamage() == right.getItemDamage()
            && ItemStack.areItemStackTagsEqual(left, right);
    }
}
