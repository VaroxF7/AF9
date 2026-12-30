package com.ashfall.upscale.dlss;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Pure Java 25 FFM ({@code java.lang.foreign.Linker}) bindings for NVIDIA Streamline
 * Manual Vulkan Hooking ({@code sl.interposer.dll} / {@code libsl.interposer.so}) — zero C++ JNI glue!
 */
public final class StreamlineNativeBindings implements AutoCloseable {

    private static final FunctionDescriptor DESC_INIT =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG);
    private static final FunctionDescriptor DESC_SHUTDOWN =
            FunctionDescriptor.of(ValueLayout.JAVA_INT);
    private static final FunctionDescriptor DESC_IS_FEATURE_SUPPORTED =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_GET_FEATURE_REQUIREMENTS =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_SET_VULKAN_INFO =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_GET_NEW_FRAME_TOKEN =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_SET_CONSTANTS =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_SET_TAG_FOR_FRAME =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_EVALUATE_FEATURE =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_GET_FEATURE_FUNCTION =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_FREE_RESOURCES =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS);

    private static final FunctionDescriptor DESC_DLSS_SET_OPTIONS =
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);

    private final Arena libraryArena;
    private final String loadedFrom;
    private final MethodHandle slInit;
    private final MethodHandle slShutdown;
    private final MethodHandle slIsFeatureSupported;
    private final MethodHandle slGetFeatureRequirements;
    private final MethodHandle slSetVulkanInfo;
    private final MethodHandle slGetNewFrameToken;
    private final MethodHandle slSetConstants;
    private final MethodHandle slSetTagForFrame;
    private final MethodHandle slEvaluateFeature;
    private final MethodHandle slGetFeatureFunction;
    private final MethodHandle slFreeResources;

    private volatile MethodHandle slDlssSetOptions;

    private StreamlineNativeBindings(
            Arena libraryArena,
            String loadedFrom,
            MethodHandle slInit,
            MethodHandle slShutdown,
            MethodHandle slIsFeatureSupported,
            MethodHandle slGetFeatureRequirements,
            MethodHandle slSetVulkanInfo,
            MethodHandle slGetNewFrameToken,
            MethodHandle slSetConstants,
            MethodHandle slSetTagForFrame,
            MethodHandle slEvaluateFeature,
            MethodHandle slGetFeatureFunction,
            MethodHandle slFreeResources
    ) {
        this.libraryArena = libraryArena;
        this.loadedFrom = loadedFrom;
        this.slInit = slInit;
        this.slShutdown = slShutdown;
        this.slIsFeatureSupported = slIsFeatureSupported;
        this.slGetFeatureRequirements = slGetFeatureRequirements;
        this.slSetVulkanInfo = slSetVulkanInfo;
        this.slGetNewFrameToken = slGetNewFrameToken;
        this.slSetConstants = slSetConstants;
        this.slSetTagForFrame = slSetTagForFrame;
        this.slEvaluateFeature = slEvaluateFeature;
        this.slGetFeatureFunction = slGetFeatureFunction;
        this.slFreeResources = slFreeResources;
    }

    public static Optional<StreamlineNativeBindings> tryLoad(List<Path> searchDirs) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac") || os.contains("darwin")) {
            return Optional.empty();
        }
        String libName = os.contains("win") ? "sl.interposer.dll" : "libsl.interposer.so";
        if (searchDirs != null) {
            for (Path dir : searchDirs) {
                if (dir == null) {
                    continue;
                }
                Path candidate = dir.resolve(libName);
                if (Files.isRegularFile(candidate)) {
                    Optional<StreamlineNativeBindings> loaded = loadFromPath(candidate);
                    if (loaded.isPresent()) {
                        return loaded;
                    }
                }
            }
        }
        return loadFromSystemName(libName);
    }

    private static Optional<StreamlineNativeBindings> loadFromPath(Path path) {
        Arena arena = Arena.ofShared();
        try {
            SymbolLookup lookup = SymbolLookup.libraryLookup(path, arena);
            return Optional.of(bind(arena, path.toAbsolutePath().toString(), lookup));
        } catch (Throwable ignored) {
            arena.close();
            return Optional.empty();
        }
    }

    private static Optional<StreamlineNativeBindings> loadFromSystemName(String libName) {
        Arena arena = Arena.ofShared();
        try {
            SymbolLookup lookup = SymbolLookup.libraryLookup(libName, arena);
            return Optional.of(bind(arena, libName, lookup));
        } catch (Throwable ignored) {
            arena.close();
            return Optional.empty();
        }
    }

    private static StreamlineNativeBindings bind(Arena arena, String origin, SymbolLookup lookup) {
        Linker linker = Linker.nativeLinker();
        return new StreamlineNativeBindings(
                arena,
                origin,
                linker.downcallHandle(req(lookup, "slInit"), DESC_INIT),
                linker.downcallHandle(req(lookup, "slShutdown"), DESC_SHUTDOWN),
                linker.downcallHandle(req(lookup, "slIsFeatureSupported"), DESC_IS_FEATURE_SUPPORTED),
                linker.downcallHandle(req(lookup, "slGetFeatureRequirements"), DESC_GET_FEATURE_REQUIREMENTS),
                linker.downcallHandle(req(lookup, "slSetVulkanInfo"), DESC_SET_VULKAN_INFO),
                linker.downcallHandle(req(lookup, "slGetNewFrameToken"), DESC_GET_NEW_FRAME_TOKEN),
                linker.downcallHandle(req(lookup, "slSetConstants"), DESC_SET_CONSTANTS),
                linker.downcallHandle(req(lookup, "slSetTagForFrame"), DESC_SET_TAG_FOR_FRAME),
                linker.downcallHandle(req(lookup, "slEvaluateFeature"), DESC_EVALUATE_FEATURE),
                linker.downcallHandle(req(lookup, "slGetFeatureFunction"), DESC_GET_FEATURE_FUNCTION),
                linker.downcallHandle(req(lookup, "slFreeResources"), DESC_FREE_RESOURCES)
        );
    }

    private static MemorySegment req(SymbolLookup lookup, String symbol) {
        return lookup.find(symbol).orElseThrow(() -> new UnsatisfiedLinkError("Missing Streamline symbol: " + symbol));
    }

    public String loadedFrom() {
        return loadedFrom;
    }

    public int init(MemorySegment prefsPtr, long sdkVersion) {
        try {
            return (int) slInit.invokeExact(prefsPtr, sdkVersion);
        } catch (Throwable t) {
            throw new IllegalStateException("slInit failed", t);
        }
    }

    public int shutdown() {
        try {
            return (int) slShutdown.invokeExact();
        } catch (Throwable t) {
            throw new IllegalStateException("slShutdown failed", t);
        }
    }

    public int isFeatureSupported(int feature, MemorySegment adapterInfoPtr) {
        try {
            return (int) slIsFeatureSupported.invokeExact(feature, adapterInfoPtr);
        } catch (Throwable t) {
            throw new IllegalStateException("slIsFeatureSupported failed", t);
        }
    }

    public int getFeatureRequirements(int feature, MemorySegment requirementsPtr) {
        try {
            return (int) slGetFeatureRequirements.invokeExact(feature, requirementsPtr);
        } catch (Throwable t) {
            throw new IllegalStateException("slGetFeatureRequirements failed", t);
        }
    }

    public int setVulkanInfo(MemorySegment vulkanInfoPtr) {
        try {
            return (int) slSetVulkanInfo.invokeExact(vulkanInfoPtr);
        } catch (Throwable t) {
            throw new IllegalStateException("slSetVulkanInfo failed", t);
        }
    }

    public int getNewFrameToken(MemorySegment outTokenPtrPtr, MemorySegment frameIndexPtr) {
        try {
            return (int) slGetNewFrameToken.invokeExact(
                    outTokenPtrPtr,
                    frameIndexPtr == null ? MemorySegment.NULL : frameIndexPtr
            );
        } catch (Throwable t) {
            throw new IllegalStateException("slGetNewFrameToken failed", t);
        }
    }

    public int setConstants(MemorySegment constantsPtr, MemorySegment frameTokenPtr, MemorySegment viewportPtr) {
        try {
            return (int) slSetConstants.invokeExact(constantsPtr, frameTokenPtr, viewportPtr);
        } catch (Throwable t) {
            throw new IllegalStateException("slSetConstants failed", t);
        }
    }

    public int setTagForFrame(
            MemorySegment frameTokenPtr,
            MemorySegment viewportPtr,
            MemorySegment tagsArrayPtr,
            int numTags,
            MemorySegment cmdBufferPtr
    ) {
        try {
            return (int) slSetTagForFrame.invokeExact(
                    frameTokenPtr,
                    viewportPtr,
                    tagsArrayPtr,
                    numTags,
                    cmdBufferPtr == null ? MemorySegment.NULL : cmdBufferPtr
            );
        } catch (Throwable t) {
            throw new IllegalStateException("slSetTagForFrame failed", t);
        }
    }

    public int evaluateFeature(
            int feature,
            MemorySegment frameTokenPtr,
            MemorySegment inputsPtrArray,
            int numInputs,
            MemorySegment cmdBufferPtr
    ) {
        try {
            return (int) slEvaluateFeature.invokeExact(
                    feature, frameTokenPtr, inputsPtrArray, numInputs, cmdBufferPtr
            );
        } catch (Throwable t) {
            throw new IllegalStateException("slEvaluateFeature failed", t);
        }
    }

    public int freeResources(int feature, MemorySegment viewportPtr) {
        try {
            return (int) slFreeResources.invokeExact(feature, viewportPtr);
        } catch (Throwable t) {
            throw new IllegalStateException("slFreeResources failed", t);
        }
    }

    /** Dynamically resolves and invokes {@code slDLSSSetOptions} via {@code slGetFeatureFunction}. */
    public int dlssSetOptions(MemorySegment viewportPtr, MemorySegment dlssOptionsPtr) {
        MethodHandle fn = this.slDlssSetOptions;
        if (fn == null) {
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment nameSeg = arena.allocateFrom("slDLSSSetOptions");
                MemorySegment fnPtrSlot = arena.allocate(ValueLayout.ADDRESS);
                int rc = (int) slGetFeatureFunction.invokeExact(StreamlineAbiLayouts.K_FEATURE_DLSS, nameSeg, fnPtrSlot);
                if (rc != StreamlineAbiLayouts.RESULT_OK) {
                    return rc;
                }
                MemorySegment addr = fnPtrSlot.get(ValueLayout.ADDRESS, 0L);
                if (addr.equals(MemorySegment.NULL)) {
                    return -1;
                }
                fn = Linker.nativeLinker().downcallHandle(addr, DESC_DLSS_SET_OPTIONS);
                this.slDlssSetOptions = fn;
            } catch (Throwable t) {
                throw new IllegalStateException("Failed to resolve slDLSSSetOptions", t);
            }
        }
        try {
            return (int) fn.invokeExact(viewportPtr, dlssOptionsPtr);
        } catch (Throwable t) {
            throw new IllegalStateException("slDLSSSetOptions failed", t);
        }
    }

    @Override
    public void close() {
        if (libraryArena.scope().isAlive()) {
            libraryArena.close();
        }
    }
}
