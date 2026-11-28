package com.yg.neipattern;

import net.minecraftforge.common.MinecraftForge;

import com.yg.neipattern.platform.nei.encode.NeiEncodeClient;
import com.yg.neipattern.platform.ui.upload.PatternUploadClient;

import cpw.mods.fml.common.FMLCommonHandler;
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
}
