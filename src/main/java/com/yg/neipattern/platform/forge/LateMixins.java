package com.yg.neipattern.platform.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import com.gtnewhorizon.gtnhmixins.ILateMixinLoader;
import com.gtnewhorizon.gtnhmixins.LateMixin;

import cpw.mods.fml.relauncher.FMLLaunchHandler;

/**
 * The upload mixins name AE2 and NEI classes, so they are added only after FML has discovered those jars: a plain
 * mixin config would fail to apply on a client without NEI.
 */
@LateMixin
public final class LateMixins implements ILateMixinLoader {

    @Override
    public String getMixinConfig() {
        return "mixins.neipattern.platform.json";
    }

    @Override
    public List<String> getMixins(Set<String> loadedMods) {
        List<String> mixins = new ArrayList<>();
        if (!loadedMods.contains("appliedenergistics2")) return mixins;
        // Bracket native encoding and follow pattern swaps inside the terminal inventory.
        mixins.addAll(Arrays.asList("PatternTermEncodeMixin", "PatternTerminalSourceMixin"));
        // The NEI route capture only exists on the physical client.
        if (FMLLaunchHandler.side()
            .isClient() && loadedMods.contains("NotEnoughItems")) {
            mixins.add("NeiPatternRouteMixin");
            // The recipe-page encode button: drawn on NEI's own recipe screen.
            mixins.add("NeiPatternEncodeMixin");
            // The pattern preview that follows the button, painted from the tail of NEI's tooltip pass.
            mixins.add("NeiTooltipPreviewMixin");
        }
        return mixins;
    }
}
