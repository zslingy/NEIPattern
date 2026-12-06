package com.yg.neipattern.platform.network;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.entity.player.EntityPlayerMP;

import com.yg.neipattern.platform.ae2.encode.NeiEncodeService;
import com.yg.neipattern.platform.ae2.encode.PagePresence;
import com.yg.neipattern.platform.ae2.encode.TerminalOptions;
import com.yg.neipattern.recipe.EncodeRecipe;
import com.yg.neipattern.recipe.PageDescriptor;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

/**
 * Recipe-page encode protocol.
 *
 * <p>
 * Three kinds of traffic share it. An encode request carries the page as the player sees it, split into parts because a
 * page holds up to 81 ingredient slots and does not fit one 1.7.10 custom payload. A page descriptor carries the whole
 * groups of alternatives, which is what the option buttons need and what the server needs to decide which
 * representative to write. A presence question carries only page keys, because NEI redraws every frame and the answer
 * must not cost a page payload per frame.
 * </p>
 */
public final class NeiEncodePackets {

    /** Rows per part: a 12-slot slice with NBT stays far below the 32 KiB custom payload limit. */
    public static final int ROWS_PER_PART = 8;

    public static final byte STATUS_ENCODED = 0, STATUS_UPLOADED = 1, STATUS_ERROR = 2;

    /** Pages asked about in one presence query; a recipe page never shows more at once. */
    public static final int MAX_PAGES_PER_QUERY = 16;

    /** The highlight mask is a fixed number of 64-bit words so its wire form cannot depend on the page's slot count. */
    public static final int MASK_WORDS = 2;

    /** Wire cap for one page's preferred-alternative list; it never needs more than the ingredient count. */
    public static final int MAX_PREFERRED_SLOTS = 128;

    /** Request flag bits. */
    public static final byte FLAG_REFINE = 1, FLAG_CRAFTABLE_FIRST = 2, FLAG_SUBSTITUTION = 4, FLAG_BE_SUBSTITUTION = 8;

    /** A page descriptor larger than this is trimmed down before it is sent; the 1.7.10 payload cap is 32 KiB. */
    private static final int MAX_DESCRIPTOR_BYTES = 20_000;

    private static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel("neipattern_encode");
    private static final Map<UUID, Partial> PARTIALS = new ConcurrentHashMap<>();
    private static boolean registered;
    private static int sequence;

    private NeiEncodePackets() {}

    public static void register() {
        if (registered) return;
        registered = true;
        CHANNEL.registerMessage(RequestHandler.class, Request.class, 0, Side.SERVER);
        CHANNEL.registerMessage(ResultHandler.class, Result.class, 1, Side.CLIENT);
        CHANNEL.registerMessage(PresenceQueryHandler.class, PresenceQuery.class, 2, Side.SERVER);
        CHANNEL.registerMessage(PresenceReplyHandler.class, PresenceReply.class, 3, Side.CLIENT);
        CHANNEL.registerMessage(PageInfoHandler.class, PageInfo.class, 4, Side.SERVER);
        CHANNEL.registerMessage(TerminalToggleHandler.class, TerminalToggle.class, 5, Side.SERVER);
    }

    public static int nextSequence() {
        return ++sequence;
    }

    public static void send(Request message) {
        CHANNEL.sendToServer(message);
    }

    public static void result(EntityPlayerMP player, Result message) {
        CHANNEL.sendTo(message, player);
    }

    /** Clears an unfinished request, e.g. when the player leaves. */
    public static void forget(UUID player) {
        PARTIALS.remove(player);
        PresenceQueryHandler.forget(player);
        PagePresence.forget(player);
    }

    public static void clear() {
        PARTIALS.clear();
        PresenceQueryHandler.clear();
        PagePresence.clear();
    }

    public static final class Request implements IMessage {

        public int sequence, part, parts;
        public boolean upload;
        /**
         * The page whose descriptor decides the ingredient representatives, and this client's switches. Both are
         * serialized in part 0 only, so only that part's instance holds them: the handler reads them out of part 0 and
         * never from whichever part happens to finish the request.
         */
        public long pageKey;
        public byte flags;
        public final EncodeRecipe recipe = new EncodeRecipe();
        public int inputFrom, inputTo, outputFrom, outputTo, inputTotal, outputTotal;

        public Request() {}

        @Override
        public void fromBytes(ByteBuf buf) {
            sequence = buf.readInt();
            part = buf.readUnsignedByte();
            parts = buf.readUnsignedByte();
            upload = buf.readBoolean();
            inputTotal = buf.readUnsignedShort();
            outputTotal = buf.readUnsignedShort();
            inputFrom = buf.readUnsignedShort();
            inputTo = buf.readUnsignedShort();
            outputFrom = buf.readUnsignedShort();
            outputTo = buf.readUnsignedShort();
            if (part < 0 || parts < 1 || part >= parts || parts > 64)
                throw new IllegalArgumentException("Invalid encode part " + part + "/" + parts);
            if (inputTo < inputFrom || inputTo > EncodeRecipe.MAX_INPUTS || inputFrom > EncodeRecipe.MAX_INPUTS)
                throw new IllegalArgumentException("Invalid input slice");
            if (outputTo < outputFrom || outputTo > EncodeRecipe.MAX_OUTPUTS || outputFrom > EncodeRecipe.MAX_OUTPUTS)
                throw new IllegalArgumentException("Invalid output slice");
            if (part == 0) {
                pageKey = buf.readLong();
                flags = buf.readByte();
                recipe.readHeader(buf);
            }
            recipe.readInputs(buf, inputTotal);
            recipe.readOutputs(buf, outputTotal);
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(sequence);
            buf.writeByte(part);
            buf.writeByte(parts);
            buf.writeBoolean(upload);
            buf.writeShort(inputTotal);
            buf.writeShort(outputTotal);
            buf.writeShort(inputFrom);
            buf.writeShort(inputTo);
            buf.writeShort(outputFrom);
            buf.writeShort(outputTo);
            if (part == 0) {
                buf.writeLong(pageKey);
                buf.writeByte(flags);
                recipe.writeHeader(buf);
            }
            recipe.writeInputs(buf, inputFrom, inputTo);
            recipe.writeOutputs(buf, outputFrom, outputTo);
        }
    }

    public static final class RequestHandler implements IMessageHandler<Request, IMessage> {

        @Override
        public IMessage onMessage(Request message, MessageContext context) {
            EntityPlayerMP player = context.getServerHandler().playerEntity;
            if (player == null) return null;
            Assembled complete = assemble(player.getUniqueID(), message);
            if (complete == null) return null;
            ServerTasks.captureSession()
                .execute(
                    () -> NeiEncodeService.handle(
                        player,
                        complete.sequence,
                        complete.recipe,
                        complete.upload,
                        complete.pageKey,
                        complete.flags));
            return null;
        }

        /**
         * Network thread: every part is appended here, and only a complete request leaves this method.
         *
         * <p>
         * The request finishes on its <em>last</em> part, while the page key and the switch flags travel only in part
         * 0. Reading them from the finishing message therefore always yields the stream defaults, and a request that
         * needs more than one payload loses both without a word: the server cannot find the page's descriptor and
         * skips the representative choice. Every crafting page is such a request, because its fixed 3x3 grid never
         * fits one part. They are carried out of part 0 instead, together with the rows.
         * </p>
         */
        private static Assembled assemble(UUID player, Request message) {
            if (message.parts == 1) return new Assembled(message);
            Partial partial = PARTIALS.computeIfAbsent(player, key -> new Partial());
            synchronized (partial) {
                if (message.part == 0) {
                    // Part 0 carries the route evidence and its rows, which are already in this instance.
                    partial.reset(message);
                } else {
                    if (partial.parts != message.parts || partial.sequence != message.sequence
                        || partial.received != message.part) {
                        PARTIALS.remove(player);
                        return null;
                    }
                    partial.recipe.inputs.addAll(message.recipe.inputs);
                    partial.recipe.outputs.addAll(message.recipe.outputs);
                    partial.received++;
                }
                if (partial.received < partial.parts) return null;
            }
            PARTIALS.remove(player);
            return partial.complete();
        }
    }

    /** One assembled request: the rows, plus the fields only its first part carried. */
    private static final class Assembled {

        final EncodeRecipe recipe;
        final int sequence;
        final boolean upload;
        final long pageKey;
        final byte flags;

        /** The single-part case, where the only message there is happens to be the first one. */
        Assembled(Request single) {
            this(single.recipe, single.sequence, single.upload, single.pageKey, single.flags);
        }

        Assembled(EncodeRecipe recipe, int sequence, boolean upload, long pageKey, byte flags) {
            this.recipe = recipe;
            this.sequence = sequence;
            this.upload = upload;
            this.pageKey = pageKey;
            this.flags = flags;
        }
    }

    private static final class Partial {

        EncodeRecipe recipe = new EncodeRecipe();
        int sequence, parts, received;
        boolean upload;
        /** Only part 0 serializes these two, so the finishing part would hand back the stream defaults. */
        long pageKey;
        byte flags;

        /** Starts a new request from its first part, which is the only one carrying the header and the two flags. */
        void reset(Request first) {
            recipe = first.recipe;
            sequence = first.sequence;
            parts = first.parts;
            upload = first.upload;
            pageKey = first.pageKey;
            flags = first.flags;
            received = 1;
        }

        Assembled complete() {
            return new Assembled(recipe, sequence, upload, pageKey, flags);
        }
    }

    public static final class Result implements IMessage {

        public int sequence;
        public byte status = STATUS_ERROR;
        public String message = "";
        public String target = "";
        public int x, y, z;
        /** Fingerprint of the pattern this request actually wrote; zero when nothing was written. */
        public long signature;

        public Result() {}

        public Result(int sequence, byte status, String message) {
            this.sequence = sequence;
            this.status = status;
            this.message = message == null ? "" : message;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            sequence = buf.readInt();
            status = buf.readByte();
            message = read(buf, 256);
            target = read(buf, 256);
            x = buf.readInt();
            y = buf.readInt();
            z = buf.readInt();
            signature = buf.readLong();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(sequence);
            buf.writeByte(status);
            ByteBufUtils.writeUTF8String(buf, message);
            ByteBufUtils.writeUTF8String(buf, target);
            buf.writeInt(x);
            buf.writeInt(y);
            buf.writeInt(z);
            buf.writeLong(signature);
        }

        private static String read(ByteBuf buf, int limit) {
            String value = ByteBufUtils.readUTF8String(buf);
            if (value == null) return "";
            return value.length() > limit ? value.substring(0, limit) : value;
        }
    }

    public static final class ResultHandler implements IMessageHandler<Result, IMessage> {

        @Override
        public IMessage onMessage(Result message, MessageContext context) {
            com.yg.neipattern.platform.nei.encode.NeiEncodeClient.result(message);
            return null;
        }
    }

    /**
     * The page as the client read it, sent when the page or the alternative NEI is drawing changes.
     *
     * <p>
     * A page with huge groups of alternatives could exceed one payload, so the client trims the groups and resends
     * rather than splitting: a descriptor is only a hint for the buttons, and a trimmed one still answers correctly for
     * the alternatives that stayed.
     * </p>
     */
    public static final class PageInfo implements IMessage {

        public byte[] payload = new byte[0];

        public PageInfo() {}

        public PageInfo(byte[] payload) {
            this.payload = payload == null ? new byte[0] : payload;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            int length = buf.readUnsignedShort();
            if (length > MAX_DESCRIPTOR_BYTES) throw new IllegalArgumentException("Page descriptor too large");
            payload = new byte[length];
            buf.readBytes(payload);
        }

        @Override
        public void toBytes(ByteBuf buf) {
            int length = Math.min(payload.length, MAX_DESCRIPTOR_BYTES);
            buf.writeShort(length);
            buf.writeBytes(payload, 0, length);
        }
    }

    public static final class PageInfoHandler implements IMessageHandler<PageInfo, IMessage> {

        @Override
        public IMessage onMessage(PageInfo message, MessageContext context) {
            final EntityPlayerMP player = context.getServerHandler().playerEntity;
            if (player == null || message.payload.length == 0) return null;
            final byte[] payload = message.payload.clone();
            // Descriptors live next to the catalog the answer comes from, on the server thread.
            ServerTasks.captureSession()
                .execute(() -> {
                    try {
                        io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.wrappedBuffer(payload);
                        PagePresence.store(player, PageDescriptor.read(buf));
                    } catch (RuntimeException malformed) {
                        // A malformed descriptor only means the button keeps its colour; never break the connection.
                    }
                });
            return null;
        }
    }

    public static void presenceQuery(PresenceQuery message) {
        CHANNEL.sendToServer(message);
    }

    public static void presenceReply(EntityPlayerMP player, PresenceReply message) {
        CHANNEL.sendTo(message, player);
    }

    public static void pageInfo(PageInfo message) {
        CHANNEL.sendToServer(message);
    }

    public static void terminalToggle(TerminalToggle message) {
        CHANNEL.sendToServer(message);
    }

    /** Asks which of up to {@link #MAX_PAGES_PER_QUERY} pages the player's network already holds a pattern for. */
    public static final class PresenceQuery implements IMessage {

        public int sequence;
        public long[] pageKeys = new long[0];
        public byte flags;
        /** Index into {@link #pageKeys} whose ingredient slots should be answered with a highlight mask, or -1. */
        public byte hovered = -1;

        public PresenceQuery() {}

        @Override
        public void fromBytes(ByteBuf buf) {
            sequence = buf.readInt();
            flags = buf.readByte();
            hovered = buf.readByte();
            int count = buf.readUnsignedByte();
            if (count > MAX_PAGES_PER_QUERY) throw new IllegalArgumentException("Too many pages: " + count);
            pageKeys = new long[count];
            for (int index = 0; index < count; index++) pageKeys[index] = buf.readLong();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(sequence);
            buf.writeByte(flags);
            buf.writeByte(hovered);
            int count = pageKeys == null ? 0 : Math.min(pageKeys.length, MAX_PAGES_PER_QUERY);
            buf.writeByte(count);
            for (int index = 0; index < count; index++) buf.writeLong(pageKeys[index]);
        }
    }

    /** The answer: one flag pair per asked page, plus the mask and the preferred alternatives of the pages. */
    public static final class PresenceReply implements IMessage {

        public int sequence;
        public boolean[] present = new boolean[0];
        /** False when the server has no descriptor for that key yet, so the client can send it again. */
        public boolean[] known = new boolean[0];
        public boolean hasMask;
        public long[] mask = new long[2];
        /** When true, one entry per asked page: the alternative each ingredient slot should show, or -1. */
        public boolean hasPreferred;
        public byte[][] preferred = new byte[0][];

        public PresenceReply() {}

        @Override
        public void fromBytes(ByteBuf buf) {
            sequence = buf.readInt();
            int count = buf.readUnsignedByte();
            if (count > MAX_PAGES_PER_QUERY) throw new IllegalArgumentException("Too many presence flags: " + count);
            present = new boolean[count];
            known = new boolean[count];
            for (int index = 0; index < count; index++) {
                byte flags = buf.readByte();
                present[index] = (flags & 1) != 0;
                known[index] = (flags & 2) != 0;
            }
            hasMask = buf.readBoolean();
            mask = new long[MASK_WORDS];
            if (hasMask) for (int index = 0; index < MASK_WORDS; index++) mask[index] = buf.readLong();
            hasPreferred = buf.readBoolean();
            if (!hasPreferred) return;
            preferred = new byte[count][];
            for (int index = 0; index < count; index++) {
                int slots = buf.readUnsignedShort();
                if (slots > MAX_PREFERRED_SLOTS)
                    throw new IllegalArgumentException("Too many preferred slots: " + slots);
                byte[] chosen = new byte[slots];
                for (int slot = 0; slot < slots; slot++) chosen[slot] = buf.readByte();
                preferred[index] = chosen;
            }
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(sequence);
            int count = present == null ? 0 : Math.min(present.length, MAX_PAGES_PER_QUERY);
            buf.writeByte(count);
            for (int index = 0; index < count; index++) {
                byte flags = (byte) ((present[index] ? 1 : 0)
                    | (known != null && index < known.length && known[index] ? 2 : 0));
                buf.writeByte(flags);
            }
            buf.writeBoolean(hasMask);
            // The mask is always two words on the wire, whatever the page's slot count produced, so the reader and the
            // writer can never disagree about its length.
            if (hasMask) for (int index = 0; index < MASK_WORDS; index++) {
                buf.writeLong(mask == null || index >= mask.length ? 0L : mask[index]);
            }
            buf.writeBoolean(hasPreferred);
            if (!hasPreferred) return;
            for (int index = 0; index < count; index++) {
                byte[] chosen = preferred != null && index < preferred.length ? preferred[index] : null;
                int slots = chosen == null ? 0 : Math.min(chosen.length, MAX_PREFERRED_SLOTS);
                buf.writeShort(slots);
                for (int slot = 0; slot < slots; slot++) buf.writeByte(chosen[slot]);
            }
        }
    }

    public static final class PresenceQueryHandler implements IMessageHandler<PresenceQuery, IMessage> {

        /** Two answers per second and player is plenty for a colour hint. */
        private static final long MIN_GAP_TICKS = 10L;
        private static final Map<UUID, Long> LAST_QUERY = new ConcurrentHashMap<>();

        @Override
        public IMessage onMessage(PresenceQuery message, MessageContext context) {
            final EntityPlayerMP player = context.getServerHandler().playerEntity;
            if (player == null) return null;
            final int sequence = message.sequence;
            final long[] keys = message.pageKeys == null ? new long[0] : message.pageKeys.clone();
            final byte flags = message.flags;
            final int hovered = message.hovered;
            // Reading the grid runs on the server thread: a network is not safe to inspect from the netty thread.
            ServerTasks.captureSession()
                .execute(() -> answer(player, sequence, keys, flags, hovered));
            return null;
        }

        private static void answer(EntityPlayerMP player, int sequence, long[] keys, byte flags, int hovered) {
            long now = player.worldObj == null ? 0L : player.worldObj.getTotalWorldTime();
            Long last = LAST_QUERY.get(player.getUniqueID());
            if (last != null && now - last < MIN_GAP_TICKS) return;
            LAST_QUERY.put(player.getUniqueID(), now);
            PresenceReply reply = new PresenceReply();
            reply.sequence = sequence;
            reply.present = new boolean[keys.length];
            reply.known = new boolean[keys.length];
            boolean refine = (flags & FLAG_REFINE) != 0;
            boolean craftableFirst = (flags & FLAG_CRAFTABLE_FIRST) != 0;
            reply.hasPreferred = craftableFirst;
            if (craftableFirst) reply.preferred = new byte[keys.length][];
            for (int index = 0; index < keys.length; index++) {
                boolean wantMask = hovered == index;
                PagePresence.Answer answer = PagePresence.answer(player, keys[index], refine, craftableFirst, wantMask);
                reply.present[index] = answer.present;
                reply.known[index] = answer.known;
                if (wantMask && answer.mask != null) {
                    reply.hasMask = true;
                    reply.mask = answer.mask;
                }
                if (craftableFirst) reply.preferred[index] = answer.preferred == null ? new byte[0] : answer.preferred;
            }
            presenceReply(player, reply);
        }

        public static void forget(UUID player) {
            LAST_QUERY.remove(player);
        }

        public static void clear() {
            LAST_QUERY.clear();
        }
    }

    public static final class PresenceReplyHandler implements IMessageHandler<PresenceReply, IMessage> {

        @Override
        public IMessage onMessage(PresenceReply message, MessageContext context) {
            com.yg.neipattern.platform.nei.encode.NeiEncodeClient.presence(message);
            return null;
        }
    }

    /** One of the two pattern-terminal switches, toggled from a recipe page. */
    public static final class TerminalToggle implements IMessage {

        public byte which;
        public boolean value;

        public TerminalToggle() {}

        public TerminalToggle(byte which, boolean value) {
            this.which = which;
            this.value = value;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            which = buf.readByte();
            value = buf.readBoolean();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeByte(which);
            buf.writeBoolean(value);
        }
    }

    public static final class TerminalToggleHandler implements IMessageHandler<TerminalToggle, IMessage> {

        @Override
        public IMessage onMessage(TerminalToggle message, MessageContext context) {
            final EntityPlayerMP player = context.getServerHandler().playerEntity;
            if (player == null) return null;
            final byte which = message.which;
            final boolean value = message.value;
            ServerTasks.captureSession()
                .execute(() -> TerminalOptions.set(player, which, value));
            return null;
        }
    }
}
