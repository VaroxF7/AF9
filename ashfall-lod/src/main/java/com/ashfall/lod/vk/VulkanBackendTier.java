package com.ashfall.lod.vk;

/**
 * 3-tier Vulkan rendering backend selector honoring {@code -Dashfall.lod.backend=auto|mesh|visbuf|indirect}.
 */
public enum VulkanBackendTier {

    /** Tier 1: {@code VK_EXT_mesh_shader} + forced Wave32 on RDNA 4 / RTX (Task Hi-Z cull -&gt; Mesh emit). */
    MESH_SHADER("mesh"),

    /** Tier 2: R32_UINT Visibility Buffer + D32F Reverse-Z + Fused Single-Pass Compute Resolve. */
    VISIBILITY_BUFFER("visbuf"),

    /** Tier 3: Universal Vulkan 1.2 / MoltenVK {@code vkCmdDrawIndexedIndirectCount} fallback. */
    INDIRECT_MULTIDRAW("indirect");

    private final String propertyValue;

    VulkanBackendTier(String propertyValue) {
        this.propertyValue = propertyValue;
    }

    public String propertyValue() {
        return propertyValue;
    }

    /**
     * Selects the optimal backend tier from hardware capabilities and optional user override
     * ({@code -Dashfall.lod.backend=auto|mesh|visbuf|indirect}).
     */
    public static VulkanBackendTier select(VulkanCapabilities caps, String preference) {
        String pref = preference == null ? "auto" : preference.trim().toLowerCase();
        return switch (pref) {
            case "mesh" -> caps.supportsMeshShaderTier() ? MESH_SHADER : fallbackBest(caps);
            case "visbuf" -> caps.supportsVisibilityBufferTier() ? VISIBILITY_BUFFER : INDIRECT_MULTIDRAW;
            case "indirect" -> INDIRECT_MULTIDRAW;
            default -> fallbackBest(caps);
        };
    }

    private static VulkanBackendTier fallbackBest(VulkanCapabilities caps) {
        if (caps.supportsMeshShaderTier()) {
            return MESH_SHADER;
        }
        if (caps.supportsVisibilityBufferTier()) {
            return VISIBILITY_BUFFER;
        }
        return INDIRECT_MULTIDRAW;
    }
}
