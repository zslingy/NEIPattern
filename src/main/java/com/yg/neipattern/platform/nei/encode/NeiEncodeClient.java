package com.yg.neipattern.platform.nei.encode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.StatCollector;

import com.yg.neipattern.platform.network.NeiEncodePackets;
import com.yg.neipattern.recipe.EncodeRecipe;
import com.yg.neipattern.recipe.PageDescriptor;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import io.netty.buffer.Unpooled;

/**
 * Client half of the recipe-page buttons: splits a draft into payload parts, registers page descriptors and reports
 * the server's answers.
 *
 * <p>
 * The colour is asked for by page key, not by a fingerprint this side computes. The server owns the question - it is
 * the only side that knows what the network holds and, with an alternative preferred over another, which stack the
 * pattern would actually be written with - so the two sides can never disagree about what "already installed" means.
 * </p>
 */
public final class NeiEncodeClient {

    private static final Queue<NeiEncodePackets.Result> RESULTS = new ConcurrentLinkedQueue<>();
    private static final Queue<NeiEncodePackets.PresenceReply> PRESENCE_REPLIES = new ConcurrentLinkedQueue<>();

    /** Answer per page key, with the moment it arrived; only the client thread writes it, the draw pass reads it. */
    private static final Map<Long, Answer> PRESENCE = new ConcurrentHashMap<>();
    /** Highlight mask per page key, valid only while fresh. */
    private static final Map<Long, Mask> MASKS = new ConcurrentHashMap<>();
    /** Per page key, the alternative each ingredient slot should show and encode with. */
    private static final Map<Long, byte[]> PREFERRED = new ConcurrentHashMap<>();
    /** Pages on screen whose answer is still unknown, in the order they were first seen. */
    private static final Map<Long, boolean[]> WANTED = new LinkedHashMap<>();
    /** The descriptor last registered with the server, per page key. */
    private static final Map<Long, Boolean> SENT = new ConcurrentHashMap<>();
    private static final Map<Integer, long[]> PENDING = new HashMap<>();
    private static final Map<Integer, Long> PENDING_HOVERED = new HashMap<>();

    /** At most two presence questions per second: this is a colour hint, not a data feed. */
    private static final long QUERY_INTERVAL_MILLIS = 500L;
    /**
     * An answer is trusted for a short while and then asked again.
     *
     * <p>
     * Without this the button could stay blue after the pattern left the network, or after uploading into a different
     * network than the one on screen. The server rebuilds its own snapshot every two seconds, so a correction shows up
     * within a few seconds.
     * </p>
     */
    private static final long ANSWER_LIFETIME_MILLIS = 3000L;
    /**
     * A blue painted from an upload's own success is re-asked this often, so a wrong one never lingers.
     *
     * <p>
     * The server's scan stays the only authority: an optimistic answer is only good until the next answer arrives.
     * </p>
     */
    private static final long PROVISIONAL_LIFETIME_MILLIS = 400L;
    /**
     * How long an upload's optimistic blue outranks a server answer of "absent".
     *
     * <p>
     * Writing a pattern into a receiver and having that receiver publish it to the catalog takes a tick or two, so a
     * scan that lands in between would pull the colour to white and then back to blue. Within this window only a
     * positive answer replaces the optimistic one; after it, the server decides alone.
     * </p>
     */
    private static final long PROVISIONAL_GRACE_MILLIS = 1200L;
    /** Recipes are browsed quickly; this keeps the maps bounded without tracking anything that is no longer drawn. */
    private static final int MAX_ANSWERS = 1024;
    private static final int MAX_SENT = 512;
    /** Uploads in flight, by request sequence, so a success can be tied back to the page it came from. */
    private static final Map<Integer, Long> UPLOADS = new HashMap<>();
    private static final int MAX_UPLOADS = 64;

    private static long lastQueryAt;
    private static int querySequence;

    private NeiEncodeClient() {}

    /** Registered on the FML bus by the client proxy so queued answers reach the client thread. */
    public static NeiEncodeClient instance() {
        return HOLDER;
    }

    private static final NeiEncodeClient HOLDER = new NeiEncodeClient();

    /**
     * Sends one draft to the server.
     *
     * <p>
     * The button colour is not set from here: only an upload that the server reports as uploaded paints an optimistic
     * blue for the page it came from, and the server's own scan confirms or corrects it a moment later. Encoding into
     * the inventory, a rejected recipe and a failed upload leave the colour alone.
     * </p>
     *
     * @param pageKey the page this draft was read from, so an upload's outcome can colour the page it came from
     */
    public static void send(EncodeRecipe recipe, boolean upload, long pageKey) {
        if (recipe == null) return;
        List<int[]> slices = slices(recipe);
        int sequence = NeiEncodePackets.nextSequence();
        if (upload && pageKey != 0L) {
            if (UPLOADS.size() > MAX_UPLOADS) UPLOADS.clear();
            UPLOADS.put(sequence, pageKey);
        }
        byte flags = EncodeSettings.flags();
        for (int part = 0; part < slices.size(); part++) {
            int[] slice = slices.get(part);
            NeiEncodePackets.Request message = new NeiEncodePackets.Request();
            message.sequence = sequence;
            message.part = part;
            message.parts = slices.size();
            message.upload = upload;
            message.pageKey = pageKey;
            message.flags = flags;
            message.inputTotal = recipe.inputs.size();
            message.outputTotal = recipe.outputs.size();
            message.inputFrom = slice[0];
            message.inputTo = slice[1];
            message.outputFrom = slice[2];
            message.outputTo = slice[3];
            copy(recipe, message.recipe);
            NeiEncodePackets.send(message);
        }
    }

    /** Row slices of one request: input rows first, then output rows, every slice within the payload budget. */
    private static List<int[]> slices(EncodeRecipe recipe) {
        List<int[]> slices = new ArrayList<>();
        int inputs = recipe.inputs.size(), outputs = recipe.outputs.size();
        int inputRow = 0, outputRow = 0;
        while (inputRow < inputs || outputRow < outputs) {
            int inputTo = Math.min(inputs, inputRow + NeiEncodePackets.ROWS_PER_PART);
            int outputTo = Math.min(outputs, outputRow + NeiEncodePackets.ROWS_PER_PART - (inputTo - inputRow));
            slices.add(new int[] { inputRow, inputTo, outputRow, outputTo });
            inputRow = inputTo;
            outputRow = outputTo;
        }
        if (slices.isEmpty()) slices.add(new int[] { 0, 0, 0, 0 });
        return slices;
    }

    /** {@code toBytes} slices the rows out of this copy, so it has to carry the whole draft, not just the header. */
    private static void copy(EncodeRecipe from, EncodeRecipe to) {
        to.crafting = from.crafting;
        to.recipeMapId = from.recipeMapId;
        to.category = from.category;
        to.categoryId = from.categoryId;
        to.circuit = from.circuit;
        to.machineTypes = from.machineTypes;
        to.inputs = from.inputs;
        to.outputs = from.outputs;
    }

    /** Network thread: only queue, the tick below runs on the client thread. */
    public static void result(NeiEncodePackets.Result message) {
        RESULTS.add(message);
    }

    /** Network thread: the presence answer is applied on the client thread. */
    public static void presence(NeiEncodePackets.PresenceReply message) {
        if (message != null) PRESENCE_REPLIES.add(message);
    }

    /**
     * True while the last server answer says the network holds this page's pattern.
     *
     * <p>
     * A stale answer keeps being shown on purpose: the colour must not blink every few seconds while it is re-checked.
     * A pattern that only went into the inventory never makes this true; blue means the network holds it.
     * </p>
     */
    public static boolean present(long pageKey) {
        if (pageKey == 0L) return false;
        Answer answer = answerFor(pageKey);
        if (answer == null || !answer.present) return false;
        return !answer.orphaned(System.currentTimeMillis());
    }

    /**
     * The answer for a page key, falling back to the same page without the cycling when the question does not depend on
     * which alternative is shown. NEI changes the key every time it cycles, and a colour that blinked on every cycle
     * would be worse than a colour that arrives a moment late.
     */
    private static Answer answerFor(long pageKey) {
        Answer answer = PRESENCE.get(pageKey);
        if (answer != null) return answer;
        if (EncodeSettings.refine()) return null;
        PageDescriptor page = PageDescriptors.cached(pageKey);
        return page == null ? null : PRESENCE.get(page.baseKey());
    }

    /**
     * The per-slot "some alternative can be made" bits for one page, or null when the server has not answered yet.
     *
     * <p>
     * The bits are not expired by time. They are only drawn while the pointer is on the page's own encode button, and
     * they are re-asked along with every freshness check of the colour, so expiring them in between would only make
     * the wash blink.
     * </p>
     */
    public static long[] mask(long pageKey) {
        Mask mask = MASKS.get(pageKey);
        if (mask == null) {
            PageDescriptor page = PageDescriptors.cached(pageKey);
            if (page != null) mask = MASKS.get(page.baseKey());
        }
        return mask == null ? null : mask.bits;
    }

    /**
     * The per-slot chosen alternative for one page, or null when the server has not answered for it.
     *
     * <p>
     * One byte per ingredient slot: the index into the page's own list of alternatives that the network can make, or
     * {@code -1} for a slot that keeps what NEI is drawing. The page draws it, the preview shows it and a click encodes
     * it, so all three agree.
     * </p>
     */
    public static byte[] preferred(long pageKey) {
        byte[] preferred = PREFERRED.get(pageKey);
        if (preferred == null) {
            PageDescriptor page = PageDescriptors.cached(pageKey);
            if (page != null) preferred = PREFERRED.get(page.baseKey());
        }
        return preferred;
    }

    /**
     * Marks a page as worth asking about, and registers its descriptor when the server has not seen this key yet.
     *
     * @param hovered whether the mouse is over this page, which is when the highlight mask is worth asking for
     */
    public static void want(long pageKey, PageDescriptor page, boolean hovered) {
        if (pageKey == 0L) return;
        if (page != null) ensureDescriptor(pageKey, page);
        Answer answer = answerFor(pageKey);
        boolean fresh = answer != null && !answer.stale();
        boolean maskFresh = !hovered || mask(pageKey) != null;
        if (fresh && maskFresh) return;
        boolean[] flags = WANTED.get(pageKey);
        if (flags == null) WANTED.put(pageKey, new boolean[] { hovered });
        else if (hovered) flags[0] = true;
    }

    /** Forgets every colour, highlight and alternative answer, e.g. when a switch that changes the question flips. */
    public static void invalidateAnswers() {
        PRESENCE.clear();
        MASKS.clear();
        PREFERRED.clear();
        WANTED.clear();
    }

    /** Sends a page descriptor once per key; the server keeps it beside the catalog it answers from. */
    private static void ensureDescriptor(long pageKey, PageDescriptor page) {
        if (SENT.containsKey(pageKey)) return;
        if (SENT.size() > MAX_SENT) SENT.clear();
        byte[] payload = encode(page);
        if (payload == null) return;
        SENT.put(pageKey, Boolean.TRUE);
        NeiEncodePackets.pageInfo(new NeiEncodePackets.PageInfo(payload));
    }

    /**
     * Serializes a descriptor, trimming its groups until the payload fits.
     *
     * <p>
     * A page with many alternatives in many slots could exceed one custom payload. Trimming keeps the alternatives the
     * page actually cycles through first, which is what the colour question is about; the alternative that is dropped
     * only means the server cannot prefer it.
     * </p>
     */
    private static byte[] encode(PageDescriptor page) {
        int[] caps = { PageDescriptor.MAX_CANDIDATES, 8, 4, 2, 1 };
        for (int cap : caps) {
            PageDescriptor candidate = page;
            if (cap != PageDescriptor.MAX_CANDIDATES) {
                candidate = copyOf(page);
                candidate.trimTo(cap);
            }
            byte[] payload = serialize(candidate);
            if (payload != null && payload.length <= 20_000) {
                page.key = candidate.key;
                return payload;
            }
        }
        return null;
    }

    private static byte[] serialize(PageDescriptor page) {
        io.netty.buffer.ByteBuf buf = Unpooled.buffer(4096);
        try {
            page.write(buf);
            byte[] payload = new byte[buf.readableBytes()];
            buf.readBytes(payload);
            return payload;
        } catch (RuntimeException unwritable) {
            return null;
        } finally {
            buf.release();
        }
    }

    /** A shallow copy whose slots can be trimmed without touching the cached descriptor. */
    private static PageDescriptor copyOf(PageDescriptor page) {
        PageDescriptor copy = new PageDescriptor();
        copy.key = page.key;
        copy.crafting = page.crafting;
        copySlotList(page.inputs, copy.inputs);
        copySlotList(page.outputs, copy.outputs);
        return copy;
    }

    private static void copySlotList(List<PageDescriptor.Slot> from, List<PageDescriptor.Slot> to) {
        for (PageDescriptor.Slot slot : from) {
            PageDescriptor.Slot copy = new PageDescriptor.Slot();
            copy.shownIndex = slot.shownIndex;
            copy.relx = slot.relx;
            copy.rely = slot.rely;
            copy.width = slot.width;
            copy.height = slot.height;
            copy.placed = slot.placed;
            copy.candidates.addAll(slot.candidates);
            to.add(copy);
        }
    }

    private static void drainPresence() {
        NeiEncodePackets.PresenceReply reply;
        while ((reply = PRESENCE_REPLIES.poll()) != null) {
            long[] asked = PENDING.remove(reply.sequence);
            if (asked == null) continue;
            Long hoveredKey = PENDING_HOVERED.remove(reply.sequence);
            boolean[] present = reply.present;
            boolean[] known = reply.known;
            int count = Math.min(asked.length, present == null ? 0 : present.length);
            long now = System.currentTimeMillis();
            if (PRESENCE.size() > MAX_ANSWERS) PRESENCE.clear();
            for (int index = 0; index < count; index++) {
                long key = asked[index];
                applyPreferred(key, reply, index);
                if (known == null || index >= known.length || !known[index]) {
                    // The server has no descriptor for this key: it was dropped, or the client restarted. Send it
                    // again and ask once more instead of leaving the button white for good.
                    PageDescriptor page = PageDescriptors.cached(key);
                    if (page != null) {
                        SENT.remove(key);
                        ensureDescriptor(key, page);
                        WANTED.put(key, new boolean[] { false });
                    }
                    continue;
                }
                Answer claimed = PRESENCE.get(key);
                // A scan that ran before the receiver published the new pattern must not undo an upload's own answer.
                if (!present[index] && claimed != null && claimed.inGrace(now)) continue;
                Answer answer = new Answer(present[index], now, false);
                PRESENCE.put(key, answer);
                // The same page with another alternative showing is a different key; when the question does not depend
                // on which one is drawn, this answer holds for all of them.
                PageDescriptor page = PageDescriptors.cached(key);
                if (page != null && !EncodeSettings.refine()) PRESENCE.putIfAbsent(page.baseKey(), answer);
            }
            if (reply.hasMask && hoveredKey != null && reply.mask != null) {
                Mask mask = new Mask(reply.mask.clone(), now);
                MASKS.put(hoveredKey, mask);
                // The wash depends on which alternatives a slot offers, never on which one NEI is cycling through, so
                // the page without its cycling answers for every permutation and the highlight survives the cycle.
                PageDescriptor page = PageDescriptors.cached(hoveredKey);
                if (page != null) MASKS.putIfAbsent(page.baseKey(), mask);
            }
        }
    }

    /**
     * Stores the alternative list of one asked page, or drops it when the answer carried none.
     *
     * <p>
     * The list depends only on which alternatives a slot offers, never on which one NEI is cycling through, so it is
     * also filed under the key without the cycling: the page keeps showing the craftable representative while NEI
     * rotates the group underneath it.
     * </p>
     */
    private static void applyPreferred(long key, NeiEncodePackets.PresenceReply reply, int index) {
        byte[] chosen = reply.hasPreferred && reply.preferred != null && index < reply.preferred.length
            ? reply.preferred[index]
            : null;
        if (chosen == null || chosen.length == 0) {
            PREFERRED.remove(key);
            return;
        }
        if (PREFERRED.size() > MAX_ANSWERS) PREFERRED.clear();
        PREFERRED.put(key, chosen);
        PageDescriptor page = PageDescriptors.cached(key);
        if (page != null) PREFERRED.putIfAbsent(page.baseKey(), chosen);
    }

    private static void askPresence() {
        if (WANTED.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (now - lastQueryAt < QUERY_INTERVAL_MILLIS) return;
        lastQueryAt = now;
        int count = Math.min(WANTED.size(), NeiEncodePackets.MAX_PAGES_PER_QUERY);
        long[] pageKeys = new long[count];
        int index = 0;
        int hovered = -1;
        List<Long> taken = new ArrayList<>(count);
        for (Map.Entry<Long, boolean[]> entry : new ArrayList<>(WANTED.entrySet())) {
            if (index >= count) break;
            pageKeys[index] = entry.getKey();
            if (entry.getValue() != null && entry.getValue()[0] && hovered < 0) hovered = index;
            taken.add(entry.getKey());
            index++;
        }
        for (Long key : taken) WANTED.remove(key);
        NeiEncodePackets.PresenceQuery query = new NeiEncodePackets.PresenceQuery();
        query.sequence = ++querySequence;
        query.pageKeys = pageKeys;
        query.flags = EncodeSettings.flags();
        query.hovered = (byte) hovered;
        PENDING.put(query.sequence, pageKeys);
        if (hovered >= 0) PENDING_HOVERED.put(query.sequence, pageKeys[hovered]);
        // A dropped answer must not leave a recipe permanently unknown.
        if (PENDING.size() > 32) {
            PENDING.clear();
            PENDING_HOVERED.clear();
        }
        NeiEncodePackets.presenceQuery(query);
    }

    @SubscribeEvent
    public void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        drainPresence();
        // Before asking, so an upload's own answer is in place for this same tick's question to confirm.
        drainResults();
        askPresence();
    }

    private static void drainResults() {
        if (RESULTS.isEmpty()) return;
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        NeiEncodePackets.Result message;
        while ((message = RESULTS.poll()) != null) {
            confirmUpload(message);
            if (player == null) continue;
            player.addChatMessage(describe(message));
        }
    }

    /**
     * Paints the button blue the moment an upload reports success.
     *
     * <p>
     * The server's scan stays the only authority on the colour, but the pattern has to be written into a receiver and
     * published from there before a scan can see it, which costs a query round. The upload itself has already proved
     * the pattern is in the network, so that answer is shown at once and marked provisional: it is re-asked within half
     * a second, a positive answer makes it permanent, and a negative one takes over after a short grace.
     * </p>
     *
     * <p>
     * Nothing is painted unless the server said the upload succeeded - a rejected recipe, a missing blank pattern or a
     * failed route leaves the colour exactly as it was.
     * </p>
     */
    private static void confirmUpload(NeiEncodePackets.Result message) {
        Long pageKey = UPLOADS.remove(message.sequence);
        if (pageKey == null) return;
        if (message.status != NeiEncodePackets.STATUS_UPLOADED) return;
        if (PRESENCE.size() > MAX_ANSWERS) PRESENCE.clear();
        long now = System.currentTimeMillis();
        PRESENCE.put(pageKey, new Answer(true, now, true));
        WANTED.put(pageKey, new boolean[] { true });
    }

    private static IChatComponent describe(NeiEncodePackets.Result message) {
        IChatComponent component;
        if (message.status == NeiEncodePackets.STATUS_UPLOADED) {
            component = new ChatComponentTranslation(
                message.message,
                new ChatComponentText(name(message.target)),
                new ChatComponentText(Integer.toString(message.x)),
                new ChatComponentText(Integer.toString(message.y)),
                new ChatComponentText(Integer.toString(message.z)));
        } else {
            component = new ChatComponentTranslation(message.message);
        }
        component.getChatStyle()
            .setColor(
                message.status == NeiEncodePackets.STATUS_ERROR ? EnumChatFormatting.RED : EnumChatFormatting.GRAY);
        return component;
    }

    private static String name(String key) {
        if (key == null || key.isEmpty()) return "";
        if (key.indexOf('.') <= 0 || key.indexOf(' ') >= 0) return key;
        if (StatCollector.canTranslate(key)) return StatCollector.translateToLocal(key);
        if (StatCollector.canTranslate(key + ".name")) return StatCollector.translateToLocal(key + ".name");
        return key;
    }

    /** One server answer and the moment it arrived, or an upload's own optimistic answer. */
    private static final class Answer {

        final boolean present;
        final long at;
        /** True while this came from an upload's success and the server has not answered for it yet. */
        final boolean provisional;

        Answer(boolean present, long at, boolean provisional) {
            this.present = present;
            this.at = at;
            this.provisional = provisional;
        }

        boolean stale() {
            long lifetime = provisional ? PROVISIONAL_LIFETIME_MILLIS : ANSWER_LIFETIME_MILLIS;
            return System.currentTimeMillis() - at > lifetime;
        }

        /**
         * A provisional blue still outranks a negative answer, so a scan that beat the pattern's publication is
         * ignored.
         */
        boolean inGrace(long now) {
            return provisional && now - at <= PROVISIONAL_GRACE_MILLIS;
        }

        /** A provisional blue that no answer ever replaced must not outlive a few seconds of doubt. */
        boolean orphaned(long now) {
            return provisional && now - at > ANSWER_LIFETIME_MILLIS;
        }
    }

    private static final class Mask {

        final long[] bits;
        final long at;

        Mask(long[] bits, long at) {
            this.bits = bits;
            this.at = at;
        }
    }
}
