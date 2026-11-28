package com.yg.neipattern.compat.nei;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;

import com.yg.neipattern.Tags;
import com.yg.neipattern.platform.ui.upload.PatternUploadClient;

import codechicken.nei.api.IConfigureNEI;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.guihook.IContainerObjectHandler;

/**
 * Discovered by NEI on the client. The upload window floats over the pattern terminal and owns every mouse
 * interaction there, so NEI must not draw its own item tooltip through the window.
 */
public final class NEINeiPatternConfig implements IConfigureNEI, IContainerObjectHandler {

    @Override
    public void loadConfig() {
        GuiContainerManager.addObjectHandler(this);
    }

    @Override
    public boolean shouldShowTooltip(GuiContainer gui) {
        return !PatternUploadClient.obscures(gui);
    }

    @Override
    public ItemStack getStackUnderMouse(GuiContainer gui, int mouseX, int mouseY) {
        // AE2 already supplies the hovered stack for NEI recipes, usages and bookmarks.
        return null;
    }

    @Override
    public boolean objectUnderMouse(GuiContainer gui, int mouseX, int mouseY) {
        return false;
    }

    @Override
    public void guiTick(GuiContainer gui) {}

    @Override
    public void refresh(GuiContainer gui) {}

    @Override
    public void load(GuiContainer gui) {}

    @Override
    public String getName() {
        return "NEI Pattern";
    }

    @Override
    public String getVersion() {
        return Tags.VERSION;
    }
}
