package com.yg.neipattern.platform.mixin;

import net.minecraft.client.gui.inventory.GuiContainer;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.yg.neipattern.platform.nei.NeiCategoryInfo;
import com.yg.neipattern.platform.ui.upload.PatternUploadClient;

import appeng.client.gui.implementations.GuiPatternTerm;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.RecipeHandlerRef;

/**
 * Sends NEI's source after the selected overlay has dispatched its fill packet, including the legacy fallback.
 * Those packets clear the draft first; the source packet follows them on the same connection. NEE replaces AE2's
 * overlay, so intercepting AE2's own handler misses it.
 */
@Mixin(value = RecipeHandlerRef.class, remap = false)
public abstract class NeiPatternRouteMixin {

    @Shadow
    @Final
    public IRecipeHandler handler;

    @Shadow
    @Final
    public int recipeIndex;

    @Shadow
    private GuiContainer prepareGui(GuiContainer gui) {
        throw new AssertionError();
    }

    @Inject(
        method = "fillCraftingGrid(Lnet/minecraft/client/gui/inventory/GuiContainer;I)V",
        at = { @At(
            value = "INVOKE",
            target = "Lcodechicken/nei/api/IOverlayHandler;overlayRecipe(Lnet/minecraft/client/gui/inventory/GuiContainer;Lcodechicken/nei/recipe/IRecipeHandler;IZ)V",
            shift = At.Shift.AFTER),
            @At(
                value = "INVOKE",
                target = "Lcodechicken/nei/api/IOverlayHandler;transferRecipe(Lnet/minecraft/client/gui/inventory/GuiContainer;Lcodechicken/nei/recipe/IRecipeHandler;II)I",
                shift = At.Shift.AFTER) },
        require = 1)
    private void neipattern$captureFill(GuiContainer gui, int multiplier, CallbackInfo ci) {
        // NEE returns zero even after dispatching a complete virtual recipe; it is not a transfer-failure flag.
        neipattern$captureRoute(gui);
    }

    @Inject(method = "craft(Lnet/minecraft/client/gui/inventory/GuiContainer;I)Z", at = @At("RETURN"), require = 1)
    private void neipattern$captureCraft(GuiContainer gui, int multiplier, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) neipattern$captureRoute(gui);
    }

    private void neipattern$captureRoute(GuiContainer gui) {
        // Use the same original screen as NEI, including when the player opened nested recipe/usage pages.
        GuiContainer terminal = prepareGui(gui);
        if (!(terminal instanceof GuiPatternTerm)) return;
        NeiCategoryInfo.Route route = NeiCategoryInfo.route(handler, recipeIndex);
        PatternUploadClient.captureHint(
            terminal,
            route.map,
            route.circuit,
            NeiCategoryInfo.category(handler),
            NeiCategoryInfo.categoryId(handler, route.map),
            NeiCategoryInfo.machineTypes(handler, route.map));
    }
}
