package com.yg.neipattern.platform.ae2.upload;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.yg.neipattern.compat.eco.EcoTargets;
import com.yg.neipattern.crafting.upload.PatternRouteProbe;
import com.yg.neipattern.crafting.upload.PatternUploadTarget;
import com.yg.neipattern.platform.gt.NativeGregTech;

import appeng.api.AEApi;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.util.IInterfaceViewable;

/** Enumerates upload targets from the grid's own node index; no world tile scan is involved. */
public final class Ae2UploadDiscovery {

    /** AE2's raw interface name when neither a custom name nor an adjacent machine exists. */
    static final String NO_ADJACENT_MACHINE = "Nothing";

    private static volatile PatternRouteProbe probe;

    private Ae2UploadDiscovery() {}

    public static PatternRouteProbe probe() {
        PatternRouteProbe current = probe;
        if (current == null) {
            current = NativeGregTech.isAvailable() ? com.yg.neipattern.platform.gt.upload.GtPatternRoutes.create()
                : PatternRouteProbe.NONE;
            probe = current;
        }
        return current;
    }

    /** Adapter factory so the optional ECO bridge can add a receiver without reaching into this package. */
    public static PatternUploadTarget targetOf(IInterfaceViewable viewable, IGridNode node, PatternRouteProbe routes) {
        return new Ae2InterfaceTarget(viewable, node, routes);
    }

    public static List<PatternUploadTarget> discover(IGrid grid) {
        if (grid == null) return Collections.emptyList();
        PatternRouteProbe routes = probe();
        routes.invalidate();
        List<PatternUploadTarget> result = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<Object, Object> domains = new IdentityHashMap<>();
        try {
            for (Class<? extends IGridHost> type : AEApi.instance()
                .registries()
                .interfaceTerminal()
                .getSupportedClasses())
                for (IGridNode node : grid.getMachines(type)) add(result, seen, domains, node, routes);
        } catch (RuntimeException ignored) {}
        for (IGridNode node : grid.getNodes()) add(result, seen, domains, node, routes);
        return result;
    }

    private static void add(List<PatternUploadTarget> result, Set<Object> seen, Map<Object, Object> domains,
        IGridNode node, PatternRouteProbe routes) {
        try {
            IGridHost machine = node.getMachine();
            if (machine == null || !seen.add(machine)) return;
            // ECO workstations and pattern buses come from the optional bridge; it reports whether it took the node.
            if (EcoTargets.discover(node, machine, routes, result, domains)) return;
            // Pattern buses belong to the domain above; other ECO components have no upload inventory.
            if (EcoTargets.isOwnedByEco(machine)) return;
            if (!(machine instanceof IInterfaceViewable)) return;
            IInterfaceViewable viewable = (IInterfaceViewable) machine;
            if (viewable.getPatterns() == null) return;
            // A missing display icon does not rule out a usable container or a native crafting provider.
            if (NO_ADJACENT_MACHINE.equals(viewable.getRawName()) && !viewable.isCraftingPatternProvider()
                && !Ae2InterfaceTarget.facesContainer(viewable)) return;
            // Respect the host's terminal visibility for every interface and pattern hatch.
            if (!viewable.shouldDisplay()) return;
            result.add(new Ae2InterfaceTarget(viewable, node, routes));
        } catch (RuntimeException rebuilding) {
            // A host can disappear while the grid is rebuilt; skip only that node.
        }
    }
}
