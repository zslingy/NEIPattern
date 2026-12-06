package com.yg.neipattern.platform.ae2.encode;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.yg.neipattern.NEIPattern;
import com.yg.neipattern.crafting.upload.PatternUploadTarget;
import com.yg.neipattern.platform.network.NeiEncodePackets;
import com.yg.neipattern.recipe.EncodeRecipe;
import com.yg.neipattern.recipe.PageDescriptor;
import com.yg.neipattern.recipe.PatternSignature;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.ISecurityGrid;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;

/**
 * Server entry point of the recipe-page button.
 *
 * <p>
 * A request is re-validated here from scratch: the work only uses the stacks that survived the wire limits, the
 * player's own permission of the network it touches, and the pattern AE2 itself produces. The client's word is never
 * enough to move anything.
 * </p>
 */
public final class NeiEncodeService {

    public static final String ERROR_BUSY = "chat.neipattern.encode.busy";
    public static final String ERROR_NO_PERMISSION = "chat.neipattern.encode.no_permission";
    public static final String ERROR_BAD_RECIPE = "chat.neipattern.encode.failed";

    /** One encode per tick window and a hard budget per minute, so an auto-clicking client cannot spam the server. */
    private static final long MIN_GAP_TICKS = 2, WINDOW_TICKS = 1200;
    private static final int WINDOW_LIMIT = 60;

    private static final Map<UUID, Integer> SEQUENCES = new HashMap<>();
    private static final Map<UUID, Limit> LIMITS = new HashMap<>();

    private NeiEncodeService() {}

    public static void handle(EntityPlayerMP player, int sequence, EncodeRecipe draft, boolean upload, long pageKey,
        byte flags) {
        if (player == null || draft == null) return;
        if (!acceptSequence(player, sequence) || !acceptRate(player)) {
            reply(player, sequence, NeiEncodePackets.STATUS_ERROR, ERROR_BUSY);
            return;
        }
        if (!draft.isEncodable()) {
            reply(player, sequence, NeiEncodePackets.STATUS_ERROR, ERROR_BAD_RECIPE);
            return;
        }
        EncodeNetworks.Access access = EncodeNetworks.of(player);
        IGrid grid = access.grid;
        if (!permitted(player, grid)) {
            reply(player, sequence, NeiEncodePackets.STATUS_ERROR, ERROR_NO_PERMISSION);
            return;
        }
        // The page's alternatives decide which representative is written, exactly as the page is drawing it.
        boolean craftableFirst = (flags & NeiEncodePackets.FLAG_CRAFTABLE_FIRST) != 0;
        PageDescriptor page = PagePresence.page(player, pageKey);
        if (page != null) report(EncodePolicy.apply(draft, page, PatternPresence.catalog(player), craftableFirst));
        else if (craftableFirst) reportMissingPage(pageKey);
        // A terminal beside the player outranks the client's copy of its switches: the terminal is the one that will be
        // used to write patterns by hand, so both paths must agree even if a sync packet is still in flight.
        TerminalOptions.Values terminal = TerminalOptions.read(player);
        boolean substitution = terminal.fromTerminal ? terminal.substitution
            : (flags & NeiEncodePackets.FLAG_SUBSTITUTION) != 0;
        boolean beSubstitution = terminal.fromTerminal ? terminal.beSubstitution
            : (flags & NeiEncodePackets.FLAG_BE_SUBSTITUTION) != 0;
        BaseActionSource source = access.source;
        PatternEncoder.Result encoded = PatternEncoder
            .encode(player, draft, grid, source, substitution, beSubstitution);
        if (!encoded.succeeded()) {
            reply(player, sequence, NeiEncodePackets.STATUS_ERROR, encoded.error);
            return;
        }
        PatternPresence.invalidate(player);
        long signature = PatternSignature.ofRecipe(draft);
        if (!upload) {
            String extra = hand(player, encoded.pattern);
            reply(player, sequence, NeiEncodePackets.STATUS_ENCODED, "chat.neipattern.encode.encoded", signature);
            if (extra != null) chat(player, extra);
            return;
        }
        DirectPatternUpload.Result uploaded = DirectPatternUpload.upload(player, encoded.pattern, draft, grid);
        if (!uploaded.succeeded()) {
            // The pattern still exists: a failed upload must not silently throw the work away.
            String extra = hand(player, encoded.pattern);
            reply(player, sequence, NeiEncodePackets.STATUS_ERROR, uploaded.error);
            if (extra != null) chat(player, extra);
            return;
        }
        PatternUploadTarget target = uploaded.target;
        NeiEncodePackets.Result result = new NeiEncodePackets.Result(
            sequence,
            NeiEncodePackets.STATUS_UPLOADED,
            "chat.neipattern.encode.uploaded");
        result.target = target.name() == null ? "" : target.name();
        result.x = target.x();
        result.y = target.y();
        result.z = target.z();
        result.signature = signature;
        NeiEncodePackets.result(player, result);
    }

    /**
     * Records that the pattern was written with an ingredient the page was not drawing at that moment.
     *
     * <p>
     * This is the only part of the switch that a player cannot see by looking at the pattern afterwards - the pattern
     * simply holds a different item - so the log keeps one line per encode that changed something, which is also what
     * makes "the switch did nothing" answerable from a log instead of from memory.
     * </p>
     */
    private static void report(int replaced) {
        if (replaced <= 0) return;
        NEIPattern.LOG.info(
            "NEI encode: wrote {} ingredient(s) the page was not drawing, chosen because the network can make them",
            replaced);
    }

    /**
     * Records that the switch was on but the server held no descriptor for the page the request named.
     *
     * <p>
     * Writing the page exactly as NEI cycles it is otherwise indistinguishable from "the network can make none of
     * these alternatives" - both leave a plain-looking pattern behind - so a broken request needs a line of its own
     * instead of looking like a recipe with nothing to prefer.
     * </p>
     */
    private static void reportMissingPage(long pageKey) {
        NEIPattern.LOG.info(
            "NEI encode: no page descriptor for key {}; the pattern keeps the alternatives the page was drawing",
            pageKey);
    }

    /** Gives the new pattern to the player and returns the extra chat key when it had to be dropped instead. */
    private static String hand(EntityPlayerMP player, ItemStack pattern) {
        if (pattern == null) return null;
        ItemStack copy = pattern.copy();
        boolean added = player.inventory.addItemStackToInventory(copy);
        if (!added && copy.stackSize > 0) {
            player.entityDropItem(copy, 0.0F);
            syncInventory(player);
            return "chat.neipattern.encode.dropped";
        }
        syncInventory(player);
        return null;
    }

    private static void syncInventory(EntityPlayerMP player) {
        player.inventory.markDirty();
        try {
            player.openContainer.detectAndSendChanges();
        } catch (RuntimeException closed) { /* The window can close mid-tick. */ }
    }

    private static void reply(EntityPlayerMP player, int sequence, byte status, String key) {
        reply(player, sequence, status, key, PatternSignature.NONE);
    }

    private static void reply(EntityPlayerMP player, int sequence, byte status, String key, long signature) {
        NeiEncodePackets.Result result = new NeiEncodePackets.Result(
            sequence,
            status,
            key == null ? ERROR_BAD_RECIPE : key);
        result.signature = signature;
        NeiEncodePackets.result(player, result);
    }

    private static void chat(EntityPlayerMP player, String key) {
        net.minecraft.util.ChatComponentTranslation message = new net.minecraft.util.ChatComponentTranslation(key);
        message.getChatStyle()
            .setColor(net.minecraft.util.EnumChatFormatting.YELLOW);
        player.addChatMessage(message);
    }

    /** A network the player may not build on is never written to. A missing network only limits uploading. */
    private static boolean permitted(EntityPlayerMP player, IGrid grid) {
        if (grid == null) return true;
        try {
            ISecurityGrid security = grid.getCache(ISecurityGrid.class);
            return security == null || security.hasPermission(player, SecurityPermissions.BUILD);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static boolean acceptSequence(EntityPlayerMP player, int sequence) {
        Integer last = SEQUENCES.get(player.getUniqueID());
        if (last != null && sequence <= last && sequence > last - 4096) return false;
        SEQUENCES.put(player.getUniqueID(), sequence);
        return true;
    }

    private static boolean acceptRate(EntityPlayerMP player) {
        long now = player.worldObj == null ? 0L : player.worldObj.getTotalWorldTime();
        Limit limit = LIMITS.computeIfAbsent(player.getUniqueID(), key -> new Limit());
        if (now - limit.last < MIN_GAP_TICKS) return false;
        if (now - limit.windowStart >= WINDOW_TICKS) {
            limit.windowStart = now;
            limit.count = 0;
        }
        if (++limit.count > WINDOW_LIMIT) return false;
        limit.last = now;
        return true;
    }

    public static void forget(EntityPlayer player) {
        if (player == null) return;
        SEQUENCES.remove(player.getUniqueID());
        LIMITS.remove(player.getUniqueID());
        PatternPresence.forget(player);
        NeiEncodePackets.forget(player.getUniqueID());
    }

    public static void clear() {
        SEQUENCES.clear();
        LIMITS.clear();
        PatternPresence.clear();
        NeiEncodePackets.clear();
    }

    private static final class Limit {

        long windowStart = -WINDOW_TICKS;
        long last = -MIN_GAP_TICKS - 1;
        int count;
    }

    public static final class Events {

        @SubscribeEvent
        public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
            forget(event.player);
        }
    }
}
