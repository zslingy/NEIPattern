package com.yg.neipattern.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.yg.neipattern.platform.nei.encode.NeiEncodeButtons;

import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.HandlerInfo;

/**
 * Draws and handles the pattern encode button on NEI recipe pages.
 *
 * <p>
 * The button is drawn in the foreground pass so it stays inside the GUI's translated coordinates, and clicks are
 * consumed before NEI reacts to them. The page width comes from the handler's own layout info, so stacked and
 * full-width recipe pages both place the button at their top right corner.
 * </p>
 *
 * <p>
 * The two injection targets are inherited Minecraft members, so they keep their SRG names here: the built jar is
 * reobfuscated and this project ships no refmap, which means an annotation string is used verbatim at runtime. NEI's
 * own members ({@code getRecipePosition}, {@code getRecipeMousePosition}, {@code getHandler}) are not obfuscated and
 * are called by name.
 * </p>
 */
@Mixin(value = GuiRecipe.class, remap = false)
public abstract class NeiPatternEncodeMixin {

    @Shadow
    private HandlerInfo handlerInfo;

    /** {@code GuiContainer#drawGuiContainerForegroundLayer(int, int)} */
    @Inject(method = "func_146979_b", at = @At("TAIL"))
    private void neipattern$drawEncodeButton(int mouseX, int mouseY, CallbackInfo ci) {
        NeiEncodeButtons.draw(neipattern$gui(), neipattern$pageWidth());
    }

    /** {@code GuiScreen#mouseClicked(int, int, int)} */
    @Inject(method = "func_73864_a", at = @At("HEAD"), cancellable = true)
    private void neipattern$clickEncodeButton(int mouseX, int mouseY, int button, CallbackInfo ci) {
        if (button != 0) return;
        if (NeiEncodeButtons.click(neipattern$gui(), neipattern$pageWidth())) ci.cancel();
    }

    private GuiRecipe<?> neipattern$gui() {
        return (GuiRecipe<?>) (Object) this;
    }

    private int neipattern$pageWidth() {
        HandlerInfo info = handlerInfo;
        int width = info == null ? HandlerInfo.DEFAULT_WIDTH : info.getWidth();
        return width > 0 ? width : HandlerInfo.DEFAULT_WIDTH;
    }
}
