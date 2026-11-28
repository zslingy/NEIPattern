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
 * Paints the encode preview on top of everything else a recipe page draws.
 *
 * <p>
 * NEI replaces the container's tooltip call with {@link GuiContainerManager#renderToolTips}, which runs after the
 * recipe page, its items and its own tooltip: the tail of that method is the last moment of the frame, so a panel drawn
 * there can never be covered. Drawing during the foreground pass does not work, because NEI paints the recipe
 * ingredients after it.
 * </p>
 */
@Mixin(value = GuiContainerManager.class, remap = false)
public abstract class NeiTooltipPreviewMixin {

    @Shadow
    public GuiContainer window;

    @Inject(method = "renderToolTips", at = @At("RETURN"))
    private void neipattern$drawEncodePreview(int mouseX, int mouseY, CallbackInfo ci) {
        EncodePreviewPanel.draw(window, mouseX, mouseY);
    }
}
