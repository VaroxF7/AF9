package com.ashfall.core.datacenter;

import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.helpers.MachineSource;

import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A crafting CPU that lives in a server rack: a Hosting Module in Crafting Calculation Mode. It is a real AE2
 * {@link CraftingCPUCluster} (so AE2's crafting service, its terminals and its job logic treat it like any crafting CPU) that has no
 * crafting blocks: its storage and co-processors are set here, and the few places where AE2 asks the cluster's core block
 * for its node, level or saving are answered by the rack ({@code CraftingCpuClusterMixin}). The service finds it through
 * {@code CraftingServiceMixin}.
 */
public final class RackCpu {

    /** Storage (bytes) of one Crafting Calculation Mode module; its co-processors come from Co-processing Modules ({@link #setCoProcessors}). */
    public static final long STORAGE = 4L * 1024 * 1024;

    private static final Map<Object, RackCpu> BY_CLUSTER = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Field STORAGE_FIELD = field("storage"), ACCELERATOR_FIELD = field("accelerator"),
            SOURCE_FIELD = field("machineSrc"), NAME_FIELD = field("myName");

    public final ServerRackAe2Machine host;
    public final CraftingCPUCluster cluster;

    RackCpu(ServerRackAe2Machine host, Component name) {
        this.host = host;
        var pos = host.getBlockPos();
        this.cluster = new CraftingCPUCluster(pos, pos);
        set(STORAGE_FIELD, STORAGE);
        set(ACCELERATOR_FIELD, 0);
        IActionHost actionHost = () -> host.getMainNode().getNode();
        set(SOURCE_FIELD, new MachineSource(actionHost));
        set(NAME_FIELD, name);
        BY_CLUSTER.put(cluster, this);
    }

    /** AE2 does one crafting step a tick and one more for each co-processor. */
    public void setCoProcessors(int count) {
        set(ACCELERATOR_FIELD, Math.max(0, count));
    }

    /** The rack CPU behind an AE2 cluster, null for AE2's own clusters. */
    public static @Nullable RackCpu of(Object cluster) {
        return BY_CLUSTER.get(cluster);
    }

    public @Nullable IGridNode node() {
        return host.getMainNode().getNode();
    }

    /** Stops the job it runs (what it holds goes back to the network's storage) and forgets the CPU. */
    void retire() {
        try {
            cluster.cancelJob();
        } catch (RuntimeException ignored) {
            // the grid is gone already
        }
        BY_CLUSTER.remove(cluster);
    }

    private void set(Field field, Object value) {
        try {
            if (field != null) field.set(cluster, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("AE2 crafting CPU field " + field.getName() + " is not writable", e);
        }
    }

    private static Field field(String name) {
        try {
            Field f = CraftingCPUCluster.class.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("AE2 crafting CPU field " + name + " is missing", e);
        }
    }
}
