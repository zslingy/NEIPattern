package com.yg.neipattern.platform.mixin;

import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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
 * The tooltip is not drawn here: NEI paints tooltips after the recipe page, so the button's lines are appended to NEI's
 * own tooltip instead, which makes them appear inside the box NEI draws last.
 * </p>
 *
 * <p>
 * The two Minecraft members are inherited, so they keep their SRG names here: the built jar is reobfuscated and this
 * project ships no refmap, which means an annotation string is used verbatim at runtime. NEI's own members
 * ({@code handleTooltip}, {@code getRecipePosition}, {@code getRecipeMousePosition}, {@code getHandler}) are not
 * obfuscated and are named as written.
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
    }

    /** {@code GuiScreen#mouseClicked(int, int, int)} */
    @Inject(method = "func_73864_a", at = @At("HEAD"), cancellable = true)
    private void neipattern$clickEncodeButton(int mouseX, int mouseY, int button, CallbackInfo ci) {
        if (button != 0) return;
        if (NeiEncodeButtons.click(neipattern$gui(), handlerInfo)) ci.cancel();
    }

    /** {@code GuiRecipe#handleTooltip(GuiContainer, int, int, List)} */
    @Inject(method = "handleTooltip", at = @At("RETURN"), cancellable = true)
    private void neipattern$encodeTooltip(GuiContainer window, int mouseX, int mouseY, List<String> currenttip,
        CallbackInfoReturnable<List<String>> cir) {
        cir.setReturnValue(NeiEncodeButtons.tooltip(neipattern$gui(), handlerInfo, cir.getReturnValue()));
    }

    private GuiRecipe<?> neipattern$gui() {
        return (GuiRecipe<?>) (Object) this;
    }
}
