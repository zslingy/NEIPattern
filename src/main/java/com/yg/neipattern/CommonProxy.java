package com.yg.neipattern;

import com.yg.neipattern.platform.ae2.encode.NeiEncodeService;
import com.yg.neipattern.platform.ae2.upload.PatternUploadService;
import com.yg.neipattern.platform.network.NeiEncodePackets;
import com.yg.neipattern.platform.network.PatternUploadPackets;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public class CommonProxy {

    public void preInit(FMLPreInitializationEvent event) {
        NEIPattern.reportButtonState();
        PatternUploadPackets.register();
        NeiEncodePackets.register();
        FMLCommonHandler.instance()
            .bus()
            .register(new PatternUploadService.Events());
        FMLCommonHandler.instance()
            .bus()
            .register(new NeiEncodeService.Events());
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }

    public void init(FMLInitializationEvent event) {
        // Registered per network so the upload window can tell when the crafting catalog changed. AE2 builds cache
        // instances from this registry, so it has to be filled before any network is created.
        appeng.api.AEApi.instance()
            .registries()
            .gridCache()
            .registerGridCache(
                com.yg.neipattern.platform.ae2.crafting.PatternCatalogCache.class,
                com.yg.neipattern.platform.ae2.crafting.PatternCatalogCache.class);
    }

    public void postInit(FMLPostInitializationEvent event) {}

    /**
     * Network and container callbacks hand their work to the server thread through
     * {@link com.yg.neipattern.platform.network.ServerTasks}; this tick drains that queue.
     */
    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!com.yg.neipattern.platform.network.ServerTasks.isRunning()) return;
        com.yg.neipattern.platform.network.ServerTasks.tick();
    }
}
