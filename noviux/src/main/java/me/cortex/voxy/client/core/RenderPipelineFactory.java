package me.cortex.voxy.client.core;

import me.cortex.voxy.client.core.rendering.hierachical.AsyncNodeManager;
import me.cortex.voxy.client.core.rendering.hierachical.HierarchicalOcclusionTraverser;
import me.cortex.voxy.client.core.rendering.hierachical.NodeCleaner;

import java.util.function.BooleanSupplier;

public class RenderPipelineFactory {
    private static AbstractRenderPipeline createIrisPipeline(RenderProperties properties, AsyncNodeManager nodeManager, NodeCleaner nodeCleaner, HierarchicalOcclusionTraverser traversal, BooleanSupplier frexSupplier) {
        var irisPipe = net.irisshaders.iris.Iris.getPipelineManager().getPipelineNullable();
        if (irisPipe == null) return null;
        if (irisPipe instanceof me.cortex.voxy.client.iris.IGetIrisVoxyPipelineData getVoxyPipeData) {
            var pipeData = getVoxyPipeData.voxy$getPipelineData();
            if (pipeData == null) return null;
            me.cortex.voxy.common.Logger.info("Creating voxy iris render pipeline");
            try {
                return new IrisVoxyRenderPipeline(properties, pipeData, nodeManager, nodeCleaner, traversal, frexSupplier);
            } catch (Exception e) {
                me.cortex.voxy.common.Logger.error("Failed to create iris render pipeline, using composite fallback", e);
                return null;
            }
        }
        return null;
    }

    public static AbstractRenderPipeline createPipeline(RenderProperties properties, AsyncNodeManager nodeManager, NodeCleaner nodeCleaner, HierarchicalOcclusionTraverser traversal, BooleanSupplier frexSupplier) {
        var cfg = me.cortex.voxy.client.config.VoxyConfig.CONFIG;
        boolean pack = me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled();
        //1. the pack carries a voxy patch (voxy.json): Voxy's own Iris integration (the pack lights and composites the LOD itself)
        if (cfg.useShaderIris() && !me.cortex.voxy.client.iris.IrisShaderPatch.DISABLED_AFTER_FAILURE && me.cortex.voxy.client.core.util.IrisUtil.IRIS_INSTALLED && pack) {
            var irisPipe = createIrisPipeline(properties, nodeManager, nodeCleaner, traversal, frexSupplier);
            if (irisPipe != null) {
                me.cortex.voxy.common.Logger.info("Voxy pipeline chosen: IRIS (shader pack provides a voxy patch)");
                return irisPipe;
            }
        }
        //2. a shader pack without a voxy patch: draw the LOD into the pack's own terrain targets (Gen 1, the pack lights it like normal terrain)
        if (pack && cfg.shaderLodExperimental && cfg.useShaderGbuffer()) {
            me.cortex.voxy.common.Logger.info("Voxy pipeline chosen: PACK G-BUFFER (shader pack without a usable voxy patch)");
            return new PackRenderPipeline(properties, nodeManager, nodeCleaner, traversal, frexSupplier);
        }
        me.cortex.voxy.common.Logger.info("Voxy pipeline chosen: NORMAL (" + (pack ? "shader pack, composite fallback" : "no shader pack") + ")");
        return new NormalRenderPipeline(properties, nodeManager, nodeCleaner, traversal, frexSupplier);
    }
}
