package com.yg.neipattern.compat.eco;

import java.util.List;
import java.util.Map;

import com.yg.neipattern.crafting.upload.MatchResult;
import com.yg.neipattern.crafting.upload.PatternContext;
import com.yg.neipattern.crafting.upload.PatternRouteProbe;
import com.yg.neipattern.crafting.upload.PatternUploadTarget;

import appeng.api.networking.IGridNode;
import cpw.mods.fml.common.Loader;

/**
 * Facade for the optional Neo ECO AE integration. No ECO type appears in this class, so it stays loadable when that mod
 * is absent; all typed work happens in {@link EcoBridge}, which is only reached after the mod check. A version mismatch
 * inside the bridge degrades to "no ECO receiver" instead of taking the upload path down with it.
 */
public final class EcoTargets {

    public static final String ECO_MODID = "neoecoae";

    private static Boolean available;
    private static boolean reportedFailure;

    private EcoTargets() {}

    public static boolean available() {
        Boolean cached = available;
        if (cached == null) {
            cached = Loader.isModLoaded(ECO_MODID);
            available = cached;
        }
        return cached;
    }

    /** True for ECO's large integrated working station interface. */
    public static boolean isWorkstation(Object viewable) {
        return available() && safe(() -> EcoBridge.isWorkstation(viewable), false);
    }

    /** Formed and online check for an ECO workstation, which AE2's own visibility test cannot express. */
    public static boolean workstationUsable(Object viewable) {
        return available() && safe(() -> EcoBridge.workstationUsable(viewable), false);
    }

    /** Route match for an ECO workstation, or null when the receiver is not one (or cannot be inspected). */
    public static MatchResult workstationMatch(Object viewable, PatternContext context) {
        return available() ? safe(() -> EcoBridge.workstationMatch(viewable, context), null) : null;
    }

    /**
     * Adds ECO-specific receivers found on the grid. Returns true when the machine was an ECO block and must not be
     * treated as a plain interface afterwards.
     */
    public static boolean discover(IGridNode node, Object machine, PatternRouteProbe routes,
        List<PatternUploadTarget> targets, Map<Object, Object> domains) {
        return available() && safe(() -> EcoBridge.discover(node, machine, routes, targets, domains), false);
    }

    /** True for any class owned by the ECO mod, so its other parts are never mistaken for AE2 interfaces. */
    public static boolean isOwnedByEco(Object machine) {
        return machine != null && machine.getClass()
            .getName()
            .startsWith("cn.dancingsnow.neoecoae.");
    }

    private static <T> T safe(java.util.function.Supplier<T> call, T fallback) {
        try {
            return call.get();
        } catch (RuntimeException | LinkageError incompatible) {
            if (!reportedFailure) {
                reportedFailure = true;
                com.yg.neipattern.NEIPattern.LOG.warn(
                    "Neo ECO AE Extension is installed but its pattern-upload API does not match; "
                        + "ECO receivers are skipped. Install a matching ECO release.",
                    incompatible);
            }
            return fallback;
        }
    }
}
