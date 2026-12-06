package com.yg.neipattern.platform.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.gtnewhorizon.gtnhmixins.ILateMixinLoader;
import com.gtnewhorizon.gtnhmixins.LateMixin;
import com.yg.neipattern.NEIPattern;

import cpw.mods.fml.relauncher.FMLLaunchHandler;

/**
 * The upload mixins name AE2 and NEI classes, so they are added only after FML has discovered those jars: a plain
 * mixin config would fail to apply on a client without NEI.
 */
@LateMixin
public final class LateMixins implements ILateMixinLoader {

    /** Same name as the mod's own logger, taken directly so loading this class never loads the mod class early. */
    private static final Logger LOG = LogManager.getLogger(NEIPattern.MODID);

    /** NEI's page widget; the freeze mixin needs it, and NEI builds without one cannot be mixed into. */
    private static final String RECIPE_WIDGET = "codechicken/nei/recipe/widget/RecipeWidget.class";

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
            // The pattern preview that follows the button, painted from the tail of NEI's draw pass.
            mixins.add("NeiPreviewMixin");
            // Freezing the page under the encode button; NEI only grew the widget this needs in 2.8.171.
            if (hasRecipeWidget()) {
                mixins.add("NeiCycleFreezeMixin");
            } else {
                LOG.warn(
                    "This NEI build has no recipe page widget, so \"pause cycling on hover\" cannot work; "
                        + "the switch stays visible but does nothing.");
            }
        }
        return mixins;
    }

    /**
     * Whether NEI ships the page widget, asked as a resource.
     *
     * <p>
     * Loading the class here would be the one thing that must not happen: a class that is already defined cannot be
     * transformed any more, so the freeze mixin would silently never apply. Asking the class loader for the resource
     * answers the same question without defining anything.
     * </p>
     */
    private static boolean hasRecipeWidget() {
        try {
            return LateMixins.class.getClassLoader()
                .getResource(RECIPE_WIDGET) != null;
        } catch (RuntimeException | LinkageError unknown) {
            return false;
        }
    }
}
