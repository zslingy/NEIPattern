package com.yg.neipattern.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.yg.neipattern.platform.ae2.upload.PatternTermEncoder;
import com.yg.neipattern.platform.ae2.upload.PatternUploadService;
import com.yg.neipattern.platform.network.ServerTasks;

import appeng.container.AEBaseContainer;
import appeng.container.implementations.ContainerPatternTerm;

/** Brackets native encoding; AE2's successful-encode listener binds the selected draft to its result. */
@Mixin(value = ContainerPatternTerm.class, remap = false)
public abstract class PatternTermEncodeMixin implements PatternTermEncoder {

    @Shadow
    public abstract void encode();

    @Override
    public void neipattern$encode() {
        encode();
    }

    @Inject(method = "encode", at = @At("HEAD"), cancellable = true, require = 1)
    private void neipattern$beforeEncode(CallbackInfo ci) {
        var player = ((AEBaseContainer) (Object) this).getPlayerInv().player;
        if (player == null || player.worldObj.isRemote) return;
        ContainerPatternTerm container = (ContainerPatternTerm) (Object) this;
        if (!ServerTasks.isServerThread()) {
            ServerTasks.captureSession()
                .execute(() -> {
                    if (player.openContainer != container) return;
                    try {
                        ((PatternTermEncoder) container).neipattern$encode();
                    } catch (RuntimeException ignored) {} finally {
                        PatternUploadService.afterEncoded(player);
                    }
                });
            ci.cancel();
            return;
        }
        PatternUploadService.beforeEncoded(container, player);
    }

    @Inject(method = "encode", at = @At("RETURN"), require = 1)
    private void neipattern$afterEncode(CallbackInfo ci) {
        var player = ((AEBaseContainer) (Object) this).getPlayerInv().player;
        if (player != null && !player.worldObj.isRemote) PatternUploadService.afterEncoded(player);
    }

    @Inject(method = "clear", at = @At("HEAD"), require = 1)
    private void neipattern$draftCleared(CallbackInfo ci) {
        var player = ((AEBaseContainer) (Object) this).getPlayerInv().player;
        if (player == null || player.worldObj.isRemote) return;
        ContainerPatternTerm container = (ContainerPatternTerm) (Object) this;
        if (ServerTasks.isServerThread()) PatternUploadService.draftCleared(player);
        else ServerTasks.captureSession()
            .execute(() -> { if (player.openContainer == container) PatternUploadService.draftCleared(player); });
    }
}
