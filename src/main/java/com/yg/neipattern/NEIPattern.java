package com.yg.neipattern;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerAboutToStartEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;

/**
 * NEI Pattern: pattern upload for AE2 pattern terminals, extracted from Neo ECO AE Extension.
 *
 * <p>
 * The mod owns two terminal buttons (open the target list, auto upload) plus the target list screen. When
 * {@code neoecoae} is installed its own copy of this feature draws the same buttons, so ours stay hidden unless the
 * config forces them.
 */
@Mod(
    modid = NEIPattern.MODID,
    version = Tags.VERSION,
    name = "NEI Pattern",
    dependencies = "required-after:appliedenergistics2;required-after:NotEnoughItems;"
        + "required-after:modularui2@[2.3.49-1.7.10,);required-after:gtnhlib;"
        + "after:gregtech;after:ae2fc;after:neenergistics;after:programmablehatches;after:neoecoae;",
    acceptedMinecraftVersions = "[1.7.10]")
public class NEIPattern {

    public static final String MODID = "neipattern";
    public static final Logger LOG = LogManager.getLogger(MODID);

    /** The other mod that ships the same terminal buttons. */
    public static final String ECO_MODID = "neoecoae";

    @SidedProxy(clientSide = "com.yg.neipattern.ClientProxy", serverSide = "com.yg.neipattern.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        Config.synchronizeConfiguration(event.getSuggestedConfigurationFile());
        proxy.preInit(event);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init(event);
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        proxy.postInit(event);
    }

    @Mod.EventHandler
    public void aboutToStart(FMLServerAboutToStartEvent event) {
        com.yg.neipattern.platform.network.ServerTasks.started();
    }

    @Mod.EventHandler
    public void stopped(FMLServerStoppedEvent event) {
        com.yg.neipattern.platform.network.ServerTasks.stopped();
        com.yg.neipattern.platform.ae2.encode.NeiEncodeService.clear();
    }

    /** True when the terminal buttons may be drawn: no competing mod, unless the config forces them. */
    public static boolean terminalButtonsEnabled() {
        return Config.forceEnableButtons || !Loader.isModLoaded(ECO_MODID);
    }

    /** Logged once at startup so a disabled button set is never a silent surprise. */
    public static void reportButtonState() {
        if (terminalButtonsEnabled()) {
            LOG.info("Pattern upload terminal buttons enabled.");
        } else {
            LOG.info(
                "{} is installed, so NEI Pattern keeps its pattern terminal buttons hidden. "
                    + "Set forceEnableButtons=true in the config to draw them anyway.",
                ECO_MODID);
        }
    }
}
