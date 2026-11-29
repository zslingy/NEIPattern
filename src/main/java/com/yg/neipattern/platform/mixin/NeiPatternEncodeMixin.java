package com.yg.neipattern.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.yg.neipattern.platform.nei.encode.EncodeOptionButtons;
import com.yg.neipattern.platform.nei.encode.NeiEncodeButtons;

import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.HandlerInfo;

/**
 * Draws and handles the pattern encode button on NEI recipe pages.
 *
 * <p>
 * The button is drawn in the foreground pass so it stays inside the GUI's translated coordinates, and clicks are
 * consumed before NEI reacts to them. Its position comes from the handler's own layout info, the same numbers NEI uses
 * to place its overlay and favourite buttons, so it sits directly above them on any recipe page.
 * </p>
 *
 * <p>
 * No tooltip is contributed here. The button's lines live in the preview box it opens at the pointer, which is drawn by
 * {@code NeiPreviewMixin}; adding them to NEI's tooltip as well would show everything twice.
 * </p>
 *
 * <p>
 * The Minecraft members are inherited, so they keep their SRG names here: the built jar is reobfuscated and this
 * project ships no refmap, which means an annotation string is used verbatim at runtime. NEI's own members
 * ({@code getRecipePosition}, {@code getRecipeMousePosition}, {@code getHandler}) are not obfuscated and are named as
 * written.
 * </p>
 */
@Mixin(value = GuiRecipe.class, remap = false)
public abstract class NeiPatternEncodeMixin {

    @Shadow
    private HandlerInfo handlerInfo;

    /** {@code GuiContainer#drawGuiContainerForegroundLayer(int, int)} */
    @Inject(method = "func_146979_b", at = @At("TAIL"))
    private void neipattern$drawEncodeButton(int mouseX, int mouseY, CallbackInfo ci) {
        NeiEncodeButtons.draw(neipattern$gui(), handlerInfo);
        // After the buttons, so the switch row and its explanation sit on top of everything the page drew.
        EncodeOptionButtons.draw(neipattern$gui(), handlerInfo, mouseX, mouseY);
    }

    /** {@code GuiScreen#mouseClicked(int, int, int)} */
    @Inject(method = "func_73864_a", at = @At("HEAD"), cancellable = true)
    private void neipattern$clickEncodeButton(int mouseX, int mouseY, int button, CallbackInfo ci) {
        if (button != 0) return;
        if (EncodeOptionButtons.click(neipattern$gui(), handlerInfo, mouseX, mouseY)) {
            ci.cancel();
            return;
        }
        if (NeiEncodeButtons.click(neipattern$gui(), handlerInfo)) ci.cancel();
    }

    private GuiRecipe<?> neipattern$gui() {
        return (GuiRecipe<?>) (Object) this;
    }
}
