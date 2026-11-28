package com.yg.neipattern.compat.eco;

import java.util.Map;

import com.yg.neipattern.crafting.upload.MatchResult;
import com.yg.neipattern.crafting.upload.PatternContext;
import com.yg.neipattern.crafting.upload.PatternRouteProbe;
import com.yg.neipattern.crafting.upload.PatternUploadTarget;
import com.yg.neipattern.platform.ae2.upload.Ae2UploadDiscovery;

import appeng.api.networking.IGridNode;
import cn.dancingsnow.neoecoae.blocks.entity.ECOLargeIntegratedWorkingStationInterfaceBlockEntity;
import cn.dancingsnow.neoecoae.blocks.entity.ECOMachineInterfaceBlockEntity;
import cn.dancingsnow.neoecoae.multiblock.cluster.NECraftingCluster;

/**
 * ECO-typed half of {@link EcoTargets}. Loading this class requires the ECO mod, so every caller checks
 * {@link EcoTargets#available()} first.
 */
final class EcoBridge {

    private EcoBridge() {}

    static boolean isWorkstation(Object viewable) {
        return viewable instanceof ECOLargeIntegratedWorkingStationInterfaceBlockEntity;
    }

    static boolean workstationUsable(Object viewable) {
        if (!(viewable instanceof ECOLargeIntegratedWorkingStationInterfaceBlockEntity workstation)) return false;
        // The workstation cluster type differs per ECO release; only the shared cluster contract matters here.
        var cluster = workstation.getCluster();
        return workstation.isFormed() && cluster != null && !cluster.isDestroyed() && cluster.getController() != null;
    }

    static MatchResult workstationMatch(Object viewable, PatternContext context) {
        if (!(viewable instanceof ECOLargeIntegratedWorkingStationInterfaceBlockEntity workstation)) return null;
        boolean materialOrder = context.hint != null && context.hint.isMaterialOrder();
        if (materialOrder) return MatchResult
            .of(MatchResult.Level.INCOMPATIBLE, "gui.neipattern.pattern_upload.reason.material_machine");
        if (context.details.isInputOnly()) return MatchResult
            .of(MatchResult.Level.INCOMPATIBLE, "gui.neipattern.pattern_upload.reason.tunnel_interface");
        if (context.inputError != null) return MatchResult.of(MatchResult.Level.INCOMPATIBLE, context.inputError);
        // The same non-mutating recipe check the workstation's own pattern catalog uses.
        if (!workstation.getWorkstationProvider()
            .accepts(context.pattern))
            return MatchResult.of(MatchResult.Level.INCOMPATIBLE, "gui.neipattern.pattern_upload.reason.recipe");
        String category = !context.processing ? "ae2:crafting"
            : context.hint != null && !context.hint.getCategoryId()
                .isEmpty() ? context.hint.getCategoryId() : "neipattern:large_workstation";
        String selection = !context.processing ? "-"
            : com.yg.neipattern.platform.gt.NativeGregTech.isAvailable()
                ? com.yg.neipattern.platform.gt.upload.GtPatternRoutes.selectionKey(context)
                : context.hint == null ? "-" : context.hint.selectionKey();
        return new MatchResult(
            context.processing ? MatchResult.Level.ROUTED : MatchResult.Level.EXACT,
            null,
            null,
            workstation.getRawName(),
            workstation.getDisplayRep(),
            "neipattern:large_workstation",
            false,
            category,
            selection);
    }

    /**
     * ECO workstations are ordinary interface targets; ECO pattern interfaces belong to a switch domain that is shown
     * once and written through one concrete bus.
     */
    static boolean discover(IGridNode node, Object machine, PatternRouteProbe routes,
        java.util.List<PatternUploadTarget> targets, Map<Object, Object> domains) {
        if (machine instanceof ECOLargeIntegratedWorkingStationInterfaceBlockEntity workstation) {
            if (!workstation.shouldDisplay()) return true;
            targets.add(Ae2UploadDiscovery.targetOf(workstation, node, routes));
            return true;
        }
        if (machine instanceof ECOMachineInterfaceBlockEntity) {
            ECOMachineInterfaceBlockEntity<?> host = (ECOMachineInterfaceBlockEntity<?>) machine;
            Object cluster = host.getCluster();
            if (!(cluster instanceof NECraftingCluster) || ((NECraftingCluster) cluster).isDestroyed()) return true;
            Object domain = ((NECraftingCluster) cluster).getPatternDomain();
            EcoPatternDomainTarget target = (EcoPatternDomainTarget) domains.get(domain);
            if (target == null) {
                target = new EcoPatternDomainTarget(host, domain);
                domains.put(domain, target);
                targets.add(target);
            } else {
                target.preferHost(host);
            }
            return true;
        }
        return false;
    }
}
