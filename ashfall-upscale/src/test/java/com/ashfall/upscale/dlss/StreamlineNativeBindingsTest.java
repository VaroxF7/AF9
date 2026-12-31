package com.ashfall.upscale.dlss;

import org.junit.jupiter.api.Test;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Calls every binding against stand-in native functions. {@code invokeExact} only fails when it runs, so a wrong
 * argument type (such as a ternary, which is passed as {@code Object}) would otherwise first show up in the game.
 */
class StreamlineNativeBindingsTest {

    private static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT;
    private static final ValueLayout.OfLong LONG = ValueLayout.JAVA_LONG;
    private static final MemoryLayout PTR = ValueLayout.ADDRESS;

    private static MemorySegment stub(Arena arena, MemoryLayout... args) {
        FunctionDescriptor desc = FunctionDescriptor.of(INT, args);
        MethodHandle ok = MethodHandles.dropArguments(
                MethodHandles.constant(int.class, 0), 0, desc.toMethodType().parameterList());
        return Linker.nativeLinker().upcallStub(ok, desc, arena);
    }

    private static MemorySegment noProcAddr(MemorySegment device, MemorySegment name) {
        return MemorySegment.NULL;
    }

    private static int featureFunction(int feature, MemorySegment name, MemorySegment out) {
        out.reinterpret(8L).set(ValueLayout.ADDRESS, 0L, setOptionsStub);
        return 0;
    }

    private static MemorySegment setOptionsStub;

    @Test
    void everyBindingCallsThrough() throws Exception {
        try (Arena arena = Arena.ofConfined()) {
            setOptionsStub = stub(arena, PTR, PTR);
            FunctionDescriptor procAddr = FunctionDescriptor.of(PTR, PTR, PTR);
            FunctionDescriptor feature = FunctionDescriptor.of(INT, INT, PTR, PTR);
            MethodHandles.Lookup self = MethodHandles.lookup();
            Map<String, MemorySegment> lib = new HashMap<>();
            lib.put("slInit", stub(arena, PTR, LONG));
            lib.put("slShutdown", stub(arena));
            lib.put("slIsFeatureSupported", stub(arena, INT, PTR));
            lib.put("slGetFeatureRequirements", stub(arena, INT, PTR));
            lib.put("slSetVulkanInfo", stub(arena, PTR));
            lib.put("slGetNewFrameToken", stub(arena, PTR, PTR));
            lib.put("slSetConstants", stub(arena, PTR, PTR, PTR));
            lib.put("slSetTagForFrame", stub(arena, PTR, PTR, PTR, INT, PTR));
            lib.put("slEvaluateFeature", stub(arena, INT, PTR, PTR, INT, PTR));
            lib.put("slFreeResources", stub(arena, INT, PTR));
            lib.put("slGetFeatureFunction", Linker.nativeLinker().upcallStub(
                    self.findStatic(getClass(), "featureFunction", feature.toMethodType()), feature, arena));
            lib.put("vkGetDeviceProcAddr", Linker.nativeLinker().upcallStub(
                    self.findStatic(getClass(), "noProcAddr", procAddr.toMethodType()), procAddr, arena));

            StreamlineNativeBindings bindings = StreamlineNativeBindings.bind(
                    Arena.ofShared(), "stand-in", name -> Optional.ofNullable(lib.get(name)));
            MemorySegment any = arena.allocate(256L);
            assertEquals(0, bindings.init(any, 1L));
            assertEquals(0, bindings.getFeatureRequirements(0, any));
            assertEquals(0, bindings.setVulkanInfo(any));
            assertEquals(0, bindings.isFeatureSupported(0, any));
            assertNull(bindings.resolveQueuePresent(1L));
            assertEquals(0, bindings.getNewFrameToken(any, any));
            assertEquals(0, bindings.setConstants(any, any, any));
            assertEquals(0, bindings.setTagForFrame(any, any, any, 1, any));
            assertEquals(0, bindings.dlssSetOptions(any, any));
            assertEquals(0, bindings.evaluateFeature(0, any, any, 1, any));
            assertEquals(0, bindings.freeResources(0, any));
            assertEquals(0, bindings.shutdown());
            bindings.close();
        }
    }
}
