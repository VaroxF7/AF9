package com.ashfall.upscale.fsr;

import com.ashfall.upscale.pipeline.IVulkanUpscaler;
import com.ashfall.upscale.pipeline.UpscaleBackendType;
import com.ashfall.upscale.pipeline.UpscaleFrameInputs;
import com.ashfall.upscale.pipeline.UpscaleQuality;
import com.ashfall.upscale.pipeline.VulkanDeviceHandles;
import com.ashfall.upscale.pipeline.VulkanImageRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.vulkan.VK12;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the whole FSR call sequence through real native calls against a stand-in for AMD's library. */
class FfxVulkanUpscalerTest {

    private static final long FSR4_ID = 0x4444L;
    private static final long FSR3_ID = 0x3333L;

    private static final VulkanDeviceHandles RX_9070_XT = new VulkanDeviceHandles(
            0x10L, 0x20L, 0x30L, 0x40L, 0, 0, 0x50L, 1, 0, 0x60L,
            VulkanDeviceHandles.VENDOR_AMD, 0x7550, "AMD Radeon RX 9070 XT", false);

    private final Arena arena = Arena.ofShared();
    private final MemorySegment fsr4Name = arena.allocateFrom("4.1.2");
    private final MemorySegment fsr3Name = arena.allocateFrom("3.1.6");

    private long pinnedVersion;
    private long chainedVkDevice;
    private int createFlags;
    private int destroyed;
    private int createResult = FfxAbiLayouts.FFX_API_RETURN_OK;
    private byte[] lastDispatch;

    @AfterEach
    void free() {
        arena.close();
    }

    @SuppressWarnings("unused")
    private int create(MemorySegment slot, MemorySegment desc, MemorySegment callbacks) {
        if (createResult != FfxAbiLayouts.FFX_API_RETURN_OK) {
            return createResult;
        }
        createFlags = desc.reinterpret(48).get(ValueLayout.JAVA_INT, 16L);
        pinnedVersion = 0L;
        for (MemorySegment d = desc; !d.equals(MemorySegment.NULL); d = d.reinterpret(16).get(ValueLayout.ADDRESS, 8L)) {
            long type = d.reinterpret(16).get(ValueLayout.JAVA_LONG, 0L);
            if (type == FfxAbiLayouts.FFX_API_DESC_TYPE_OVERRIDE_VERSION) {
                pinnedVersion = d.reinterpret(24).get(ValueLayout.JAVA_LONG, 16L);
            } else if (type == FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_BACKEND_VK) {
                chainedVkDevice = d.reinterpret(40).get(ValueLayout.JAVA_LONG, 16L);
            }
        }
        slot.reinterpret(8).set(ValueLayout.JAVA_LONG, 0L, 0xC0L);
        return FfxAbiLayouts.FFX_API_RETURN_OK;
    }

    @SuppressWarnings("unused")
    private int destroy(MemorySegment slot, MemorySegment callbacks) {
        destroyed++;
        return FfxAbiLayouts.FFX_API_RETURN_OK;
    }

    @SuppressWarnings("unused")
    private int configure(MemorySegment slot, MemorySegment desc) {
        return FfxAbiLayouts.FFX_API_RETURN_OK;
    }

    @SuppressWarnings("unused")
    private int query(MemorySegment slot, MemorySegment rawDesc) {
        MemorySegment desc = rawDesc.reinterpret(56);
        if (desc.get(ValueLayout.JAVA_LONG, 0L) == FfxAbiLayouts.FFX_API_QUERY_DESC_TYPE_GET_VERSIONS) {
            desc.get(ValueLayout.ADDRESS, 32L).reinterpret(8).set(ValueLayout.JAVA_LONG, 0L, 2L);
            MemorySegment ids = desc.get(ValueLayout.ADDRESS, 40L);
            if (!ids.equals(MemorySegment.NULL)) {
                ids.reinterpret(16).setAtIndex(ValueLayout.JAVA_LONG, 0, FSR4_ID);
                ids.reinterpret(16).setAtIndex(ValueLayout.JAVA_LONG, 1, FSR3_ID);
                MemorySegment names = desc.get(ValueLayout.ADDRESS, 48L).reinterpret(16);
                names.setAtIndex(ValueLayout.ADDRESS, 0, fsr4Name);
                names.setAtIndex(ValueLayout.ADDRESS, 1, fsr3Name);
            }
        } else {
            desc.set(ValueLayout.ADDRESS, 24L, pinnedVersion == FSR3_ID ? fsr3Name : fsr4Name);
        }
        return FfxAbiLayouts.FFX_API_RETURN_OK;
    }

    @SuppressWarnings("unused")
    private int dispatch(MemorySegment slot, MemorySegment desc) {
        lastDispatch = desc.reinterpret(432).toArray(ValueLayout.JAVA_BYTE);
        return FfxAbiLayouts.FFX_API_RETURN_OK;
    }

    private FfxVulkanUpscaler upscaler() throws Exception {
        Map<String, MemorySegment> symbols = new HashMap<>();
        symbols.put("ffxCreateContext", stub("create", 3));
        symbols.put("ffxDestroyContext", stub("destroy", 2));
        symbols.put("ffxConfigure", stub("configure", 2));
        symbols.put("ffxQuery", stub("query", 2));
        symbols.put("ffxDispatch", stub("dispatch", 2));
        return new FfxVulkanUpscaler(FfxNativeBindings.bindSymbols("stand-in",
                name -> Optional.ofNullable(symbols.get(name))));
    }

    private MemorySegment stub(String method, int args) throws Exception {
        Class<?>[] types = new Class<?>[args];
        ValueLayout[] layouts = new ValueLayout[args];
        for (int i = 0; i < args; i++) {
            types[i] = MemorySegment.class;
            layouts[i] = ValueLayout.ADDRESS;
        }
        MethodHandle handle = MethodHandles.lookup()
                .bind(this, method, MethodType.methodType(int.class, types));
        return Linker.nativeLinker().upcallStub(handle, FunctionDescriptor.of(ValueLayout.JAVA_INT, layouts), arena);
    }

    @Test
    void usesFsr4AndPinsFsr3WhenMachineLearningIsOff() throws Exception {
        FfxVulkanUpscaler upscaler = upscaler();
        IVulkanUpscaler.ProbeResult probe = upscaler.probe(RX_9070_XT);
        assertTrue(probe.supported(), probe.reason());
        assertEquals(UpscaleBackendType.FSR4_ML, probe.detectedBackend());

        upscaler.resize(1280, 720, 1920, 1080, UpscaleQuality.QUALITY);
        assertTrue(upscaler.isReady());
        assertEquals(UpscaleBackendType.FSR4_ML, upscaler.backendType());
        assertTrue(upscaler.providerName().contains("4.1.2"));
        assertEquals(0L, pinnedVersion, "the SDK must be free to pick the newest version");
        assertEquals(RX_9070_XT.vkDevice(), chainedVkDevice);
        assertNotEquals(0, createFlags & FfxAbiLayouts.FFX_UPSCALE_ENABLE_DEPTH_INVERTED);

        upscaler.setAllowMlUpgrade(false);
        upscaler.resize(1280, 720, 1920, 1080, UpscaleQuality.QUALITY);
        assertEquals(FSR3_ID, pinnedVersion);
        assertEquals(UpscaleBackendType.FSR3_1, upscaler.backendType());
        assertEquals(1, destroyed);

        upscaler.close();
        assertEquals(2, destroyed);
    }

    @Test
    void handsTheFrameToTheSdk() throws Exception {
        FfxVulkanUpscaler upscaler = upscaler();
        upscaler.probe(RX_9070_XT);
        upscaler.resize(1280, 720, 1920, 1080, UpscaleQuality.QUALITY);
        assertTrue(upscaler.dispatch(frame()).executed());

        MemorySegment desc = MemorySegment.ofArray(lastDispatch);
        assertEquals(0x77L, desc.get(ValueLayout.JAVA_LONG_UNALIGNED, 16L));
        assertEquals(1L, desc.get(ValueLayout.JAVA_LONG_UNALIGNED, 24L));   // colour
        assertEquals(2L, desc.get(ValueLayout.JAVA_LONG_UNALIGNED, 72L));   // depth
        assertEquals(3L, desc.get(ValueLayout.JAVA_LONG_UNALIGNED, 120L));  // motion vectors
        assertEquals(4L, desc.get(ValueLayout.JAVA_LONG_UNALIGNED, 312L));  // output
        assertEquals(0.25f, desc.get(ValueLayout.JAVA_FLOAT_UNALIGNED, 360L));
        assertEquals(1280.0f, desc.get(ValueLayout.JAVA_FLOAT_UNALIGNED, 368L));
        assertEquals(1280, desc.get(ValueLayout.JAVA_INT_UNALIGNED, 376L));
        assertEquals(1920, desc.get(ValueLayout.JAVA_INT_UNALIGNED, 384L));
        upscaler.close();
    }

    @Test
    void readsMessagesOfTheSdk() throws Throwable {
        StringBuilder received = new StringBuilder();
        MemorySegment callback = FfxNativeBindings.messageCallback(received::append, arena);
        MethodHandle call = Linker.nativeLinker().downcallHandle(callback,
                FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        MemorySegment text = arena.allocateFrom("frameTimeDelta is wrong", StandardCharsets.UTF_16LE);
        call.invokeExact(1, text);
        assertEquals("frameTimeDelta is wrong", received.toString());
    }

    @Test
    void reportsWhenTheSdkRefusesToStart() throws Exception {
        FfxVulkanUpscaler upscaler = upscaler();
        upscaler.probe(RX_9070_XT);
        createResult = FfxAbiLayouts.FFX_API_RETURN_ERROR_RUNTIME_ERROR;
        upscaler.resize(1280, 720, 1920, 1080, UpscaleQuality.QUALITY);
        assertFalse(upscaler.isReady());
        assertFalse(upscaler.dispatch(frame()).executed());
        assertEquals(0, destroyed);
    }

    private static UpscaleFrameInputs frame() {
        float[] m = new float[16];
        float[] v = new float[3];
        return new UpscaleFrameInputs(0x77L,
                image(1, 1280, 720, VK12.VK_FORMAT_R8G8B8A8_UNORM), image(2, 1280, 720, VK12.VK_FORMAT_D32_SFLOAT),
                image(3, 1280, 720, VK12.VK_FORMAT_R16G16_SFLOAT), VulkanImageRef.EMPTY, VulkanImageRef.EMPTY,
                image(4, 1920, 1080, VK12.VK_FORMAT_R8G8B8A8_UNORM),
                1280, 720, 1920, 1080, 0.25f, -0.25f, 1280, 720, 16.6f, 1.0f, 0.05f, 1000.0f, 1.2f,
                true, false, false, true, 0.35f, m, m, m, m, v, v, v, v, 1L);
    }

    private static VulkanImageRef image(long handle, int width, int height, int format) {
        return new VulkanImageRef(handle, handle + 100, 0L, format, VK12.VK_IMAGE_LAYOUT_GENERAL,
                width, height, 1, 1, VK12.VK_IMAGE_USAGE_SAMPLED_BIT, 0);
    }
}
