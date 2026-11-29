package com.yg.neipattern.recipe;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.network.ByteBufUtils;
import io.netty.buffer.ByteBuf;

/**
 * One NEI recipe page resolved into pattern contents, plus the route evidence the upload selector needs.
 *
 * <p>
 * The draft is built on the client from what the page actually shows and is rebuilt from the wire on the server; no
 * stack is trusted just because the client sent it. Limits are enforced on both ends.
 * </p>
 */
public final class EncodeRecipe {

    /** AE2 writes at most 81 processing inputs and 27 outputs; crafting patterns are fixed at 9 in and 1 out. */
    public static final int MAX_INPUTS = 81, MAX_OUTPUTS = 27, MAX_MACHINES = 16, MAX_CATEGORY = 128;

    public boolean crafting;
    /** GregTech recipe map id; empty for every other NEI category. */
    public String recipeMapId = "";
    /** Display name of the NEI category; empty for crafting tables. */
    public String category = "";
    /** Language-independent NEI category identity, used only by player-defined upload mappings. */
    public String categoryId = "";
    /** The virtual circuit GregTech's NEI page carries, or null. */
    public ItemStack circuit;
    public List<ItemStack> machineTypes = new ArrayList<>();
    public List<DraftStack> inputs = new ArrayList<>();
    public List<DraftStack> outputs = new ArrayList<>();
    /**
     * The alternatives NEI cycles through, one list per slot, parallel to {@link #inputs} and {@link #outputs}.
     *
     * <p>
     * Only the first candidate is ever shown on the page. Keeping the whole group is what lets the presence check
     * ignore which one the page happens to be showing and lets the server pick one the network can actually make. It
     * never travels with an encode request: the request carries the resolved stacks, and the page descriptor carries
     * these lists.
     * </p>
     */
    public List<List<DraftStack>> inputCandidates = new ArrayList<>();
    public List<List<DraftStack>> outputCandidates = new ArrayList<>();
    /**
     * Client-only geometry of each slot as NEI draws it: {@code {relx, rely, width, height}}, parallel to the slots.
     */
    public List<int[]> inputRects = new ArrayList<>();
    public List<int[]> outputRects = new ArrayList<>();
    /**
     * Set by the client read when the chosen {@link Variant} actually replaced or added an input. It never travels: the
     * server rebuilds the draft from the wire and uses the stacks it receives as they are.
     */
    public boolean converted;

    /**
     * How a page is read while building a draft.
     *
     * <p>
     * A GregTech page marks an input that the recipe keeps instead of consuming; drawing it as a consumed stack is what
     * a pattern can express on its own, and a programming circuit is what makes the machine use the right one. The
     * circuit variants exist for players who carry the toolkit that asks for them.
     * </p>
     */
    public enum Variant {

        /** The page as NEI draws it; a not-consumed input is written as a consumed stack of one. */
        PLAIN,
        /** A not-consumed input becomes the programming circuit that stands for it. */
        CIRCUITS,
        /** The same, plus an empty reset circuit when the page has no not-consumed input at all. */
        CIRCUITS_WITH_RESET;

        public boolean circuits() {
            return this != PLAIN;
        }

        public boolean resetWhenNone() {
            return this == CIRCUITS_WITH_RESET;
        }
    }

    /** A draft that cannot produce a pattern is rejected before anything is encoded. */
    public boolean hasInput() {
        for (DraftStack stack : inputs) if (!stack.isEmpty()) return true;
        return false;
    }

    public boolean hasOutput() {
        for (DraftStack stack : outputs) if (!stack.isEmpty()) return true;
        return false;
    }

    /** Crafting patterns take their output from the grid, so only the input side has to be present. */
    public boolean isEncodable() {
        return hasInput() && (crafting || hasOutput());
    }

    public void writeHeader(ByteBuf buf) {
        buf.writeBoolean(crafting);
        writeString(buf, recipeMapId);
        writeString(buf, category);
        writeString(buf, categoryId);
        ByteBufUtils.writeItemStack(buf, circuit);
        // A NEI category can list more catalysts than the wire cap; the extra ones would not change the routing.
        int machines = Math.min(machineTypes.size(), MAX_MACHINES);
        buf.writeByte(machines);
        for (int index = 0; index < machines; index++) ByteBufUtils.writeItemStack(buf, machineTypes.get(index));
    }

    public void readHeader(ByteBuf buf) {
        crafting = buf.readBoolean();
        recipeMapId = readString(buf, MAX_CATEGORY);
        category = readString(buf, MAX_CATEGORY);
        categoryId = readString(buf, 512);
        circuit = ByteBufUtils.readItemStack(buf);
        int machines = buf.readUnsignedByte();
        if (machines > MAX_MACHINES) throw new IllegalArgumentException("Too many machine types");
        machineTypes = new ArrayList<>(machines);
        for (int index = 0; index < machines; index++) {
            ItemStack machine = ByteBufUtils.readItemStack(buf);
            if (machine != null) machineTypes.add(machine);
        }
    }

    public void writeInputs(ByteBuf buf, int from, int to) {
        buf.writeByte(Math.max(0, to - from));
        for (int index = from; index < to; index++) inputs.get(index)
            .write(buf);
    }

    public void readInputs(ByteBuf buf, int expectedTotal) {
        int count = buf.readUnsignedByte();
        if (inputs.size() + count > MAX_INPUTS || inputs.size() + count > expectedTotal)
            throw new IllegalArgumentException("Too many pattern inputs");
        for (int index = 0; index < count; index++) inputs.add(DraftStack.read(buf));
    }

    public void writeOutputs(ByteBuf buf, int from, int to) {
        buf.writeByte(Math.max(0, to - from));
        for (int index = from; index < to; index++) outputs.get(index)
            .write(buf);
    }

    public void readOutputs(ByteBuf buf, int expectedTotal) {
        int count = buf.readUnsignedByte();
        if (outputs.size() + count > MAX_OUTPUTS || outputs.size() + count > expectedTotal)
            throw new IllegalArgumentException("Too many pattern outputs");
        for (int index = 0; index < count; index++) outputs.add(DraftStack.read(buf));
    }

    private static void writeString(ByteBuf buf, String value) {
        ByteBufUtils.writeUTF8String(buf, value == null ? "" : value);
    }

    private static String readString(ByteBuf buf, int limit) {
        String value = ByteBufUtils.readUTF8String(buf);
        if (value == null) return "";
        return value.length() > limit ? value.substring(0, limit) : value;
    }
}
