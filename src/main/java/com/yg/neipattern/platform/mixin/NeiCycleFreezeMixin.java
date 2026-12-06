package com.yg.neipattern.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.yg.neipattern.platform.nei.encode.RecipeCycleFreeze;

import codechicken.nei.recipe.widget.RecipeWidget;

/**
 * Freezes one NEI page's cycling while the pointer rests on that page's pattern encode button.
 *
 * <p>
 * NEI advances a page's alternatives inside its own draw pass, once every twenty ticks, and only when
 * {@code isCycleFrozen} says no. Overriding that one answer keeps everything else NEI does per frame untouched: the
 * widget keeps its rhythm, so releasing the freeze advances exactly one step instead of jumping through the ticks that
 * passed meanwhile. NEI's own "freeze cycle on hover" setting is a different question - it is off by default and only
 * counts an ingredient or one of NEI's own buttons, neither of which this button is.
 * </p>
 *
 * <p>
 * {@code require = 0} because the method is NEI's own private decision: a version that words it differently should
 * leave the page cycling rather than break the game. {@code LateMixins} only adds this mixin when NEI ships the class
 * at all.
 * </p>
 */
@Mixin(value = RecipeWidget.class, remap = false)
public abstract class NeiCycleFreezeMixin {

    @Inject(method = "isCycleFrozen", at = @At("RETURN"), cancellable = true, require = 0)
    private void neipattern$freezeCycleOnEncodeButton(int mouseX, int mouseY, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) return;
        if (!RecipeCycleFreeze.frozen(this)) return;
        cir.setReturnValue(true);
    }
}
