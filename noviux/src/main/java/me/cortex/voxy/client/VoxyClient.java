package me.cortex.voxy.client;

import me.cortex.voxy.client.core.gl.Capabilities;
import me.cortex.voxy.client.core.rendering.util.SharedIndexBuffer;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.commonImpl.VoxyCommon;

/** Forge 1.20.1 port of Voxy's client entry helpers (local, personal use). */
public class VoxyClient {
    public static void initVoxyClient() {
        Capabilities.init();//Ensure clinit is called

        boolean systemSupported = Capabilities.INSTANCE.compute && Capabilities.INSTANCE.indirectParameters;
        if (!systemSupported) {
            Logger.error("Voxy is unsupported on your system.");
        }

        if (systemSupported) {
            SharedIndexBuffer.INSTANCE.id();
            VoxyCommon.setInstanceFactory(VoxyClientInstance::new);
            if (!Capabilities.INSTANCE.subgroup) {
                Logger.warn("GPU does not support subgroup operations, expect some performance degradation");
            }
        }
    }

    public static boolean isFrexActive() {
        return false;
    }

    public static int getOcclusionDebugState() {
        return 0;
    }

    public static boolean disableSodiumChunkRender() {
        return false;
    }
}
