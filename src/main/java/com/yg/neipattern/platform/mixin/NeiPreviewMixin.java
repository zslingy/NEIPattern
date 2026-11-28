package com.yg.neipattern.platform.mixin;

import net.minecraft.client.gui.inventory.GuiContainer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.yg.neipattern.platform.nei.encode.EncodePreviewPanel;

import codechicken.nei.guihook.GuiContainerManager;

/**
 * Paints the encode preview above the recipe page.
 *
 * <p>
 * {@code renderObjects} is the pass NEI uses to draw recipe ingredients, so it certainly runs; its tail is reached
 * after
 * every draw handler and after NEI's own item drawing, in untranslated screen coordinates. That is where the preview
 * box is painted, so the page underneath never covers it.
 * </p>
 */
@Mixin(value = GuiContainerManager.class, remap = false)
public abstract class NeiPreviewMixin {

    @Shadow
    public GuiContainer window;

    @Inject(method = "renderObjects", at = @At("RETURN"))
    private void neipattern$drawEncodePreview(int mouseX, int mouseY, CallbackInfo ci) {
        EncodePreviewPanel.objectsPass(window, mouseX, mouseY);
    }
}
