package com.yg.neipattern;

import net.minecraftforge.common.MinecraftForge;

import com.yg.neipattern.platform.nei.encode.NeiEncodeClient;
import com.yg.neipattern.platform.ui.upload.PatternUploadClient;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;

public class ClientProxy extends CommonProxy {

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        super.preInit(event);
        var patternUpload = new PatternUploadClient();
        // Forge bus: GUI/render events. FML bus: the client tick that hands network replies to the GUI.
        MinecraftForge.EVENT_BUS.register(patternUpload);
        FMLCommonHandler.instance()
            .bus()
            .register(patternUpload);
        // Recipe-page encode answers are delivered on the network thread and shown from this tick.
        FMLCommonHandler.instance()
            .bus()
            .register(NeiEncodeClient.instance());
    }

    @Override
    public void postInit(FMLPostInitializationEvent event) {
        super.postInit(event);
        // Loading this class now rather than on the first container screen means a hook that cannot be applied shows up
        // in the log instead of crashing the moment the player opens an inventory.
        try {
            Class.forName("codechicken.nei.guihook.GuiContainerManager");
            NEIPattern.LOG.info("NEI tooltip hook ready: the encode preview is drawn on recipe pages.");
        } catch (Throwable failure) {
            NEIPattern.LOG.error("NEI tooltip hook could not be applied; the encode preview stays hidden", failure);
        }
    }
}
