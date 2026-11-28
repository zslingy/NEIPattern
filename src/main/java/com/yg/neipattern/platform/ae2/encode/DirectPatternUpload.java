package com.yg.neipattern.platform.ae2.encode;

import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.yg.neipattern.crafting.upload.PatternContext;
import com.yg.neipattern.crafting.upload.PatternSlotAccess;
import com.yg.neipattern.crafting.upload.PatternTargetSelector;
import com.yg.neipattern.crafting.upload.PatternTransfer;
import com.yg.neipattern.crafting.upload.PatternUploadMappings;
import com.yg.neipattern.crafting.upload.PatternUploadTarget;
import com.yg.neipattern.crafting.upload.RouteHint;
import com.yg.neipattern.platform.ae2.upload.Ae2UploadDiscovery;
import com.yg.neipattern.recipe.EncodeRecipe;

import appeng.api.networking.IGrid;

/**
 * Puts a freshly encoded pattern straight into the receiver it belongs to, without a terminal window.
 *
 * <p>
 * This is the same selection and the same read-back transfer the terminal buttons use; the only difference is that the
 * source is the pattern this request just encoded instead of the terminal's output slot.
 * </p>
 */
public final class DirectPatternUpload {

    public static final String ERROR_NO_NETWORK = "chat.neipattern.encode.no_network";

    private DirectPatternUpload() {}

    public static final class Result {

        public final PatternUploadTarget target;
        public final String error;

        private Result(PatternUploadTarget target, String error) {
            this.target = target;
            this.error = error;
        }

        public boolean succeeded() {
            return target != null;
        }
    }

    public static Result upload(EntityPlayerMP player, ItemStack pattern, EncodeRecipe draft, IGrid grid) {
        if (grid == null) return fail(ERROR_NO_NETWORK);
        if (pattern == null || draft == null) return fail(PatternEncoder.ERROR_FAILED);
        RouteHint hint = new RouteHint(
            draft.recipeMapId,
            draft.circuit,
            draft.category,
            draft.categoryId,
            -1,
            draft.machineTypes);
        PatternContext context = PatternContext.of(pattern, hint, player.worldObj, grid);
        if (context == null) return fail(PatternEncoder.ERROR_FAILED);
        List<PatternTargetSelector.Evaluation> evaluations = PatternTargetSelector
            .evaluateAll(Ae2UploadDiscovery.discover(grid), context, grid);
        PatternTargetSelector.AutoChoice choice = PatternTargetSelector
            .choose(evaluations, PatternUploadMappings.get(player, context, evaluations));
        if (choice.selected == null) return fail(choice.reason);
        PatternUploadTarget target = choice.selected.target;
        PatternSlotAccess.SlotRef receiver = target.slots()
            .physical(choice.selected.freeSlot);
        if (receiver == null || receiver.access == null) return fail(PatternEncoder.ERROR_FAILED);
        PatternTransfer.Result moved = PatternTransfer
            .move(new EncodedPattern(pattern), 0, receiver.access, receiver.slot, context.pattern);
        return moved.succeeded() ? new Result(target, null) : fail(moved.reason);
    }

    private static Result fail(String reason) {
        return new Result(null, reason == null ? PatternEncoder.ERROR_FAILED : reason);
    }

    /** The single pattern this request produced; it exists only for the duration of one transfer. */
    private static final class EncodedPattern implements PatternSlotAccess {

        private ItemStack stack;

        EncodedPattern(ItemStack stack) {
            this.stack = stack;
        }

        @Override
        public int size() {
            return 1;
        }

        @Override
        public ItemStack get(int slot) {
            return slot == 0 ? stack : null;
        }

        @Override
        public boolean accepts(int slot, ItemStack candidate) {
            return slot == 0 && candidate != null;
        }

        @Override
        public void set(int slot, ItemStack value) {
            if (slot == 0) stack = value;
        }

        @Override
        public void changed() {}

        @Override
        public boolean isLive() {
            return true;
        }
    }
}
