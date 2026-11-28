package com.yg.neipattern.platform.nei.encode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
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
import com.yg.neipattern.recipe.PatternSignature;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Client half of the recipe-page button: splits a draft into payload parts and reports the server's answer. */
public final class NeiEncodeClient {

    private static final Queue<NeiEncodePackets.Result> RESULTS = new ConcurrentLinkedQueue<>();
    private static final Queue<NeiEncodePackets.PresenceReply> PRESENCE_REPLIES = new ConcurrentLinkedQueue<>();

    /** Answer per signature; only the client thread writes it, the draw pass reads it. */
    private static final Map<Long, Boolean> PRESENCE = new ConcurrentHashMap<>();
    /** Recipes on screen whose answer is still unknown, in the order they were first seen. */
    private static final Set<Long> WANTED = new LinkedHashSet<>();
    private static final Map<Integer, long[]> PENDING = new HashMap<>();

    /** At most two presence questions per second: this is a colour hint, not a data feed. */
    private static final long QUERY_INTERVAL_MILLIS = 500L;

    private static long lastQueryAt;
    private static int querySequence;
    private static long lastSentSignature = PatternSignature.NONE;

    private NeiEncodeClient() {}

    /** Registered on the FML bus by the client proxy so queued answers reach the client thread. */
    public static NeiEncodeClient instance() {
        return HOLDER;
    }

    private static final NeiEncodeClient HOLDER = new NeiEncodeClient();

    public static void send(EncodeRecipe recipe, boolean upload) {
        send(recipe, upload, PatternSignature.NONE);
    }

    public static void send(EncodeRecipe recipe, boolean upload, long signature) {
        if (recipe == null) return;
        lastSentSignature = signature;
        List<int[]> slices = slices(recipe);
        int sequence = NeiEncodePackets.nextSequence();
        for (int part = 0; part < slices.size(); part++) {
            int[] slice = slices.get(part);
            NeiEncodePackets.Request message = new NeiEncodePackets.Request();
            message.sequence = sequence;
            message.part = part;
            message.parts = slices.size();
            message.upload = upload;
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

    /** True only when the server confirmed the pattern; an unknown recipe draws as a plain button. */
    public static boolean present(long signature) {
        return signature != PatternSignature.NONE && Boolean.TRUE.equals(PRESENCE.get(signature));
    }

    /** Marks a recipe as worth asking about; the tick below batches the question. */
    public static void want(long signature) {
        if (signature == PatternSignature.NONE) return;
        if (PRESENCE.containsKey(signature)) return;
        WANTED.add(signature);
    }

    private static void drainPresence() {
        NeiEncodePackets.PresenceReply reply;
        while ((reply = PRESENCE_REPLIES.poll()) != null) {
            long[] asked = PENDING.remove(reply.sequence);
            if (asked == null) continue;
            boolean[] present = reply.present;
            int count = Math.min(asked.length, present == null ? 0 : present.length);
            for (int index = 0; index < count; index++) PRESENCE.put(asked[index], present[index]);
        }
    }

    private static void askPresence() {
        if (WANTED.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (now - lastQueryAt < QUERY_INTERVAL_MILLIS) return;
        lastQueryAt = now;
        int count = Math.min(WANTED.size(), NeiEncodePackets.MAX_SIGNATURES);
        long[] signatures = new long[count];
        int index = 0;
        for (Long signature : new ArrayList<>(WANTED)) {
            if (index >= count) break;
            signatures[index++] = signature;
            WANTED.remove(signature);
        }
        NeiEncodePackets.PresenceQuery query = new NeiEncodePackets.PresenceQuery();
        query.sequence = ++querySequence;
        query.signatures = signatures;
        PENDING.put(query.sequence, signatures);
        // A dropped answer must not leave a recipe permanently unknown.
        if (PENDING.size() > 32) PENDING.clear();
        NeiEncodePackets.presenceQuery(query);
    }

    @SubscribeEvent
    public void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        drainPresence();
        askPresence();
        if (RESULTS.isEmpty()) return;
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        NeiEncodePackets.Result message;
        while ((message = RESULTS.poll()) != null) {
            if (player == null) continue;
            if (message.status != NeiEncodePackets.STATUS_ERROR && lastSentSignature != PatternSignature.NONE) {
                // The pattern is in the network now, so the next redraw of that page can turn blue without asking.
                PRESENCE.put(lastSentSignature, Boolean.TRUE);
            }
            player.addChatMessage(describe(message));
        }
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
}
