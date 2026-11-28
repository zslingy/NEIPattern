package com.yg.neipattern.recipe;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.storage.data.IAEStack;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import cpw.mods.fml.common.network.ByteBufUtils;
import io.netty.buffer.ByteBuf;

/**
 * One ingredient slot of a NEI recipe page, already resolved to the single alternative the player can see.
 *
 * <p>
 * A slot holds an item, a fluid, or nothing at all: processing patterns keep empty slots to preserve the page order.
 * Only registry names travel on the wire, so a fluid is re-resolved on the server against the same registry.
 * </p>
 */
public final class DraftStack {

    public static final byte EMPTY = 0, ITEM = 1, FLUID = 2;
    /** Defensive wire limits; a NEI page never produces these. */
    private static final int MAX_FLUID_NAME = 64;
    private static final long MAX_AMOUNT = 1_000_000_000L;

    public final byte kind;
    public final ItemStack item;
    public final FluidStack fluid;
    public final int amount;

    private DraftStack(byte kind, ItemStack item, FluidStack fluid, int amount) {
        this.kind = kind;
        this.item = item;
        this.fluid = fluid;
        this.amount = amount;
    }

    public static DraftStack empty() {
        return new DraftStack(EMPTY, null, null, 0);
    }

    public static DraftStack ofItem(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return empty();
        ItemStack copy = stack.copy();
        int count = Math.max(1, copy.stackSize);
        copy.stackSize = 1;
        return new DraftStack(ITEM, copy, null, count);
    }

    public static DraftStack ofFluid(FluidStack stack) {
        if (stack == null || stack.getFluid() == null) return empty();
        int amount = Math.max(1, stack.amount);
        return new DraftStack(FLUID, null, stack.copy(), amount);
    }

    public boolean isEmpty() {
        return kind == EMPTY;
    }

    /** Item form with the full amount restored, or null for an empty slot. */
    public ItemStack toItemStack() {
        if (kind != ITEM || item == null) return null;
        ItemStack copy = item.copy();
        copy.stackSize = Math.max(1, Math.min(amount, copy.getMaxStackSize()));
        return copy;
    }

    public FluidStack toFluidStack() {
        if (kind != FLUID || fluid == null) return null;
        FluidStack copy = fluid.copy();
        copy.amount = Math.max(1, amount);
        return copy;
    }

    /** The AE2 form written into a pattern; null for an empty slot. */
    public IAEStack<?> toAE() {
        if (kind == ITEM) {
            AEItemStack stack = AEItemStack.create(item);
            if (stack == null) return null;
            stack.setStackSize(amount);
            return stack;
        }
        if (kind == FLUID) {
            AEFluidStack stack = AEFluidStack.create(fluid);
            if (stack == null) return null;
            stack.setStackSize(amount);
            return stack;
        }
        return null;
    }

    public void write(ByteBuf buf) {
        buf.writeByte(kind);
        if (kind == ITEM) {
            ByteBufUtils.writeItemStack(buf, item);
            buf.writeInt(amount);
        } else if (kind == FLUID) {
            String name = FluidRegistry.getFluidName(fluid);
            ByteBufUtils.writeUTF8String(buf, name == null ? "" : name);
            buf.writeInt(amount);
        }
    }

    public static DraftStack read(ByteBuf buf) {
        byte kind = buf.readByte();
        if (kind == ITEM) {
            ItemStack stack = ByteBufUtils.readItemStack(buf);
            int amount = buf.readInt();
            if (stack == null || amount <= 0 || amount > MAX_AMOUNT) return empty();
            return ofItem(stack).withAmount(amount);
        }
        if (kind == FLUID) {
            String name = ByteBufUtils.readUTF8String(buf);
            int amount = buf.readInt();
            if (name == null || name.isEmpty() || name.length() > MAX_FLUID_NAME) return empty();
            if (amount <= 0 || amount > MAX_AMOUNT) return empty();
            if (FluidRegistry.getFluid(name) == null) return empty();
            FluidStack stack = new FluidStack(FluidRegistry.getFluid(name), 1);
            return ofFluid(stack).withAmount(amount);
        }
        return empty();
    }

    private DraftStack withAmount(int value) {
        return new DraftStack(kind, item, fluid, value);
    }
}
