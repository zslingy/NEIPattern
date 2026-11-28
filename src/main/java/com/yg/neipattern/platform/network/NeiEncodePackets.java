package com.yg.neipattern.platform.network;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.entity.player.EntityPlayerMP;

import com.yg.neipattern.platform.ae2.encode.NeiEncodeService;
import com.yg.neipattern.recipe.EncodeRecipe;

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
 * A page holds up to 81 ingredient slots, which does not fit one 1.7.10 custom payload, so a request is split into
 * parts. Part 0 carries the route evidence; every part carries a slice of rows. The server assembles the whole draft
 * before it encodes anything, and a part that arrives out of order discards the unfinished request instead of
 * producing a half-filled pattern.
 * </p>
 */
public final class NeiEncodePackets {

    /** Rows per part: a 12-slot slice with NBT stays far below the 32 KiB custom payload limit. */
    public static final int ROWS_PER_PART = 8;

    public static final byte STATUS_ENCODED = 0, STATUS_UPLOADED = 1, STATUS_ERROR = 2;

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
    }

    public static void clear() {
        PARTIALS.clear();
    }

    public static final class Request implements IMessage {

        public int sequence, part, parts;
        public boolean upload;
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
            if (part == 0) recipe.readHeader(buf);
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
            if (part == 0) recipe.writeHeader(buf);
            recipe.writeInputs(buf, inputFrom, inputTo);
            recipe.writeOutputs(buf, outputFrom, outputTo);
        }
    }

    public static final class RequestHandler implements IMessageHandler<Request, IMessage> {

        @Override
        public IMessage onMessage(Request message, MessageContext context) {
            EntityPlayerMP player = context.getServerHandler().playerEntity;
            if (player == null) return null;
            EncodeRecipe complete = assemble(player.getUniqueID(), message);
            if (complete == null) return null;
            int sequence = message.sequence;
            boolean upload = message.upload;
            ServerTasks.captureSession()
                .execute(() -> NeiEncodeService.handle(player, sequence, complete, upload));
            return null;
        }

        /** Network thread: every part is appended here, and only a complete request leaves this method. */
        private static EncodeRecipe assemble(UUID player, Request message) {
            if (message.parts == 1) return message.recipe;
            Partial partial = PARTIALS.computeIfAbsent(player, key -> new Partial());
            synchronized (partial) {
                if (message.part == 0) {
                    // Part 0 carries the route evidence, and its rows are already in this instance.
                    partial.recipe = message.recipe;
                    partial.sequence = message.sequence;
                    partial.parts = message.parts;
                    partial.received = 1;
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
            return partial.recipe;
        }
    }

    private static final class Partial {

        EncodeRecipe recipe = new EncodeRecipe();
        int sequence, parts, received;
    }

    public static final class Result implements IMessage {

        public int sequence;
        public byte status = STATUS_ERROR;
        public String message = "";
        public String target = "";
        public int x, y, z;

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
}
