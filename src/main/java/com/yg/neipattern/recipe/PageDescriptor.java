package com.yg.neipattern.recipe;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.ByteBuf;

/**
 * One NEI recipe page as the buttons need to reason about it.
 *
 * <p>
 * A draft already resolves every slot to the single alternative NEI is drawing. The descriptor keeps the whole group
 * instead, which is what the three option buttons are about: "any of these" is invisible to a single stack, and the
 * server cannot decide whether to prefer a craftable representative without seeing the alternatives. It is also the
 * only thing the client re-sends when the page or its cycling changes, so the per-frame colour question stays a list of
 * keys.
 * </p>
 *
 * <p>
 * {@link #key} is a content fingerprint of everything that can change the answer: the crafting flag, each slot's
 * alternatives and the alternative NEI currently shows. Two pages with the same key must get the same colour, so a page
 * that cycles to another alternative is a different key on purpose - the fallback of "no craftable representative" is
 * the shown one, which is exactly what changed.
 * </p>
 */
public final class PageDescriptor {

    /** Wire cap for one slot's alternatives; the GUI cap is the same number. */
    public static final int MAX_CANDIDATES = 16;

    public long key;
    public boolean crafting;
    public final List<Slot> inputs = new ArrayList<>();
    public final List<Slot> outputs = new ArrayList<>();

    /** One recipe slot: the alternatives NEI cycles through, plus which one it is drawing right now. */
    public static final class Slot {

        public int shownIndex;
        public final List<DraftStack> candidates = new ArrayList<>();
        /** Client-only placement as NEI draws it; never serialized, unused on the server. */
        public int relx, rely, width = 1, height = 1;
        /**
         * Whether the page actually draws this slot at {@link #relx}/{@link #rely}.
         *
         * <p>
         * A slot whose position is unknown - GregTech reads its products from the recipe, not from the page, so a
         * product the page does not draw has no position at all - must not be painted at the page origin, which is
         * what a default {@code 0, 0} would do.
         * </p>
         */
        public boolean placed;

        public Slot() {}

        Slot(DraftStack shown, List<DraftStack> candidates, int[] rect) {
            if (rect != null && rect.length >= 4) {
                placed = true;
                relx = rect[0];
                rely = rect[1];
                width = Math.max(1, rect[2]);
                height = Math.max(1, rect[3]);
            }
            if (candidates != null) for (DraftStack candidate : candidates) {
                if (candidate == null || candidate.isEmpty() || this.candidates.size() >= MAX_CANDIDATES) continue;
                this.candidates.add(candidate);
            }
            if (this.candidates.isEmpty() && shown != null && !shown.isEmpty()) this.candidates.add(shown);
            String shownToken = token(shown);
            for (int index = 0; index < this.candidates.size(); index++) {
                if (token(this.candidates.get(index)).equals(shownToken)) {
                    shownIndex = index;
                    break;
                }
            }
        }

        /** The alternative NEI is drawing, or an empty slot when this one has none. */
        public DraftStack shown() {
            if (candidates.isEmpty()) return DraftStack.empty();
            int index = shownIndex < 0 || shownIndex >= candidates.size() ? 0 : shownIndex;
            return candidates.get(index);
        }

        public boolean isEmpty() {
            return candidates.isEmpty();
        }
    }

    public static PageDescriptor of(EncodeRecipe draft) {
        PageDescriptor page = new PageDescriptor();
        if (draft == null) return page;
        page.crafting = draft.crafting;
        for (int index = 0; index < draft.inputs.size(); index++) {
            page.inputs.add(
                new Slot(
                    draft.inputs.get(index),
                    index < draft.inputCandidates.size() ? draft.inputCandidates.get(index) : null,
                    index < draft.inputRects.size() ? draft.inputRects.get(index) : null));
        }
        for (int index = 0; index < draft.outputs.size(); index++) {
            page.outputs.add(
                new Slot(
                    draft.outputs.get(index),
                    index < draft.outputCandidates.size() ? draft.outputCandidates.get(index) : null,
                    index < draft.outputRects.size() ? draft.outputRects.get(index) : null));
        }
        page.key = page.contentKey();
        return page;
    }

    /** Fingerprint of the page as the colour answer sees it. */
    public long contentKey() {
        return digest(true);
    }

    /**
     * The same fingerprint with the cycling ignored.
     *
     * <p>
     * NEI cycles a slot's alternatives on a timer, so a page that keeps the same recipe produces a new key every
     * second.
     * When the colour does not care which alternative is shown, an answer for one of those keys answers all of them;
     * this
     * key is how the client finds it instead of flashing white on every cycle.
     * </p>
     */
    public long baseKey() {
        return digest(false);
    }

    private long digest(boolean includeShown) {
        StringBuilder text = new StringBuilder(256);
        text.append(crafting ? 'c' : 'p');
        text.append(includeShown ? 's' : 'a');
        for (Slot slot : inputs) append(text, slot, includeShown);
        text.append('\u0002');
        for (Slot slot : outputs) append(text, slot, includeShown);
        if (text.length() <= 2) return PatternSignature.NONE;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(
                    text.toString()
                        .getBytes(StandardCharsets.UTF_8));
            long value = 0L;
            for (int index = 0; index < 8; index++) value = (value << 8) | (hash[index] & 0xFFL);
            return value == PatternSignature.NONE ? 1L : value;
        } catch (NoSuchAlgorithmException unavailable) {
            return text.toString()
                .hashCode() & 0xFFFFFFFFL;
        }
    }

    private static void append(StringBuilder text, Slot slot, boolean includeShown) {
        if (slot == null || slot.candidates.isEmpty()) {
            text.append("-;");
            return;
        }
        if (includeShown) text.append(slot.shownIndex);
        text.append(':');
        for (DraftStack candidate : slot.candidates) {
            text.append(token(candidate))
                .append('x')
                .append(candidate.amount)
                .append(',');
        }
        text.append(';');
    }

    /** Identity of one stack as the comparisons here need it: item identity, or the fluid's name. */
    public static String token(DraftStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        if (stack.kind == DraftStack.FLUID) return PatternSignature.fluidToken(stack.fluid);
        return PatternSignature.itemToken(stack.item);
    }

    /** Keeps at most {@code cap} alternatives per slot, so a page with huge groups still fits one payload. */
    public void trimTo(int cap) {
        trim(inputs, cap);
        trim(outputs, cap);
        key = contentKey();
    }

    private static void trim(List<Slot> slots, int cap) {
        int limit = Math.max(1, Math.min(cap, MAX_CANDIDATES));
        for (Slot slot : slots) {
            while (slot.candidates.size() > limit) slot.candidates.remove(slot.candidates.size() - 1);
            if (slot.shownIndex >= slot.candidates.size()) slot.shownIndex = 0;
        }
    }

    public void write(ByteBuf buf) {
        buf.writeLong(key);
        buf.writeBoolean(crafting);
        writeSlots(buf, inputs, EncodeRecipe.MAX_INPUTS);
        writeSlots(buf, outputs, EncodeRecipe.MAX_OUTPUTS);
    }

    private static void writeSlots(ByteBuf buf, List<Slot> slots, int limit) {
        int count = Math.min(slots.size(), limit);
        buf.writeShort(count);
        for (int index = 0; index < count; index++) {
            Slot slot = slots.get(index);
            int candidates = Math.min(slot.candidates.size(), MAX_CANDIDATES);
            buf.writeByte(candidates);
            buf.writeByte(slot.shownIndex < candidates ? slot.shownIndex : 0);
            for (int candidate = 0; candidate < candidates; candidate++) slot.candidates.get(candidate)
                .write(buf);
        }
    }

    public static PageDescriptor read(ByteBuf buf) {
        PageDescriptor page = new PageDescriptor();
        page.key = buf.readLong();
        page.crafting = buf.readBoolean();
        readSlots(buf, page.inputs, EncodeRecipe.MAX_INPUTS);
        readSlots(buf, page.outputs, EncodeRecipe.MAX_OUTPUTS);
        return page;
    }

    private static void readSlots(ByteBuf buf, List<Slot> into, int limit) {
        int count = buf.readUnsignedShort();
        if (count > limit) throw new IllegalArgumentException("Too many page slots: " + count);
        for (int index = 0; index < count; index++) {
            int candidates = buf.readUnsignedByte();
            if (candidates > MAX_CANDIDATES) throw new IllegalArgumentException("Too many candidates: " + candidates);
            Slot slot = new Slot();
            slot.shownIndex = buf.readUnsignedByte();
            for (int candidate = 0; candidate < candidates; candidate++) slot.candidates.add(DraftStack.read(buf));
            if (slot.shownIndex >= slot.candidates.size()) slot.shownIndex = 0;
            into.add(slot);
        }
    }
}
