package com.ashfall.upscale.fsr;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Pure Java 25 FFM ({@code java.lang.foreign.Linker}) bindings for AMD FidelityFX SDK 2.x Vulkan
 * ({@code amd_fidelityfx_vk.dll} / {@code libamd_fidelityfx_vk.so}) — zero C++ JNI glue!
 *
 * <p>Loading the signed AMD FidelityFX loader DLL enables transparent automatic driver upgrades
 * to FSR 4 ML on RDNA 4 GPUs (such as AMD Radeon RX 9070 XT) while running FSR 3.1 on all
 * other Vulkan 1.2 GPUs.
 */
public final class FfxNativeBindings implements AutoCloseable {

    private static final FunctionDescriptor DESC_CREATE_CONTEXT = FunctionDescriptor.of(
            ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_DESTROY_CONTEXT = FunctionDescriptor.of(
            ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_CONFIGURE = FunctionDescriptor.of(
            ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_QUERY = FunctionDescriptor.of(
            ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
    private static final FunctionDescriptor DESC_DISPATCH = FunctionDescriptor.of(
            ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);

    private final Arena libraryArena;
    private final String loadedFrom;
    private final MethodHandle ffxCreateContext;
    private final MethodHandle ffxDestroyContext;
    private final MethodHandle ffxConfigure;
    private final MethodHandle ffxQuery;
    private final MethodHandle ffxDispatch;

    private FfxNativeBindings(
            Arena libraryArena,
            String loadedFrom,
            MethodHandle ffxCreateContext,
            MethodHandle ffxDestroyContext,
            MethodHandle ffxConfigure,
            MethodHandle ffxQuery,
            MethodHandle ffxDispatch
    ) {
        this.libraryArena = libraryArena;
        this.loadedFrom = loadedFrom;
        this.ffxCreateContext = ffxCreateContext;
        this.ffxDestroyContext = ffxDestroyContext;
        this.ffxConfigure = ffxConfigure;
        this.ffxQuery = ffxQuery;
        this.ffxDispatch = ffxDispatch;
    }

    /**
     * Attempts to dynamically load the AMD FidelityFX Vulkan library from explicit search directories
     * or system library paths. Returns {@link Optional#empty()} cleanly if unavailable (e.g. macOS/offline).
     */
    public static Optional<FfxNativeBindings> tryLoad(List<Path> searchDirs) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac") || os.contains("darwin")) {
            return Optional.empty();
        }
        List<String> libNames = os.contains("win")
                ? List.of("amd_fidelityfx_vk.dll", "amd_fidelityfx_loader_vk.dll")
                : List.of("libamd_fidelityfx_vk.so", "libamd_fidelityfx_loader_vk.so");

        List<Path> candidates = new ArrayList<>();
        if (searchDirs != null) {
            for (Path dir : searchDirs) {
                if (dir == null) {
                    continue;
                }
                for (String name : libNames) {
                    Path p = dir.resolve(name);
                    if (Files.isRegularFile(p)) {
                        candidates.add(p);
                    }
                }
            }
        }

        // First try explicit file candidates
        for (Path candidate : candidates) {
            Optional<FfxNativeBindings> loaded = loadFromPath(candidate);
            if (loaded.isPresent()) {
                return loaded;
            }
        }

        // Fall back to OS dynamic loader search path
        for (String name : libNames) {
            Optional<FfxNativeBindings> loaded = loadFromSystemName(name);
            if (loaded.isPresent()) {
                return loaded;
            }
        }
        return Optional.empty();
    }

    private static Optional<FfxNativeBindings> loadFromPath(Path path) {
        Arena arena = Arena.ofShared();
        try {
            SymbolLookup lookup = SymbolLookup.libraryLookup(path, arena);
            return Optional.of(bindSymbols(arena, path.toAbsolutePath().toString(), lookup));
        } catch (Throwable ignored) {
            arena.close();
            return Optional.empty();
        }
    }

    private static Optional<FfxNativeBindings> loadFromSystemName(String libName) {
        Arena arena = Arena.ofShared();
        try {
            SymbolLookup lookup = SymbolLookup.libraryLookup(libName, arena);
            return Optional.of(bindSymbols(arena, libName, lookup));
        } catch (Throwable ignored) {
            arena.close();
            return Optional.empty();
        }
    }

    private static FfxNativeBindings bindSymbols(Arena arena, String origin, SymbolLookup lookup) {
        Linker linker = Linker.nativeLinker();
        MethodHandle create = linker.downcallHandle(require(lookup, "ffxCreateContext"), DESC_CREATE_CONTEXT);
        MethodHandle destroy = linker.downcallHandle(require(lookup, "ffxDestroyContext"), DESC_DESTROY_CONTEXT);
        MethodHandle configure = linker.downcallHandle(require(lookup, "ffxConfigure"), DESC_CONFIGURE);
        MethodHandle query = linker.downcallHandle(require(lookup, "ffxQuery"), DESC_QUERY);
        MethodHandle dispatch = linker.downcallHandle(require(lookup, "ffxDispatch"), DESC_DISPATCH);
        return new FfxNativeBindings(arena, origin, create, destroy, configure, query, dispatch);
    }

    private static MemorySegment require(SymbolLookup lookup, String symbol) {
        return lookup.find(symbol).orElseThrow(() -> new UnsatisfiedLinkError("Missing FFX symbol: " + symbol));
    }

    public String loadedFrom() {
        return loadedFrom;
    }

    public int createContext(MemorySegment contextOutPtr, MemorySegment descHeaderPtr, MemorySegment memCallbacksPtr) {
        try {
            return (int) ffxCreateContext.invokeExact(
                    contextOutPtr,
                    descHeaderPtr,
                    memCallbacksPtr == null ? MemorySegment.NULL : memCallbacksPtr
            );
        } catch (Throwable t) {
            throw new IllegalStateException("ffxCreateContext invocation failed", t);
        }
    }

    public int destroyContext(MemorySegment contextPtr, MemorySegment memCallbacksPtr) {
        try {
            return (int) ffxDestroyContext.invokeExact(
                    contextPtr,
                    memCallbacksPtr == null ? MemorySegment.NULL : memCallbacksPtr
            );
        } catch (Throwable t) {
            throw new IllegalStateException("ffxDestroyContext invocation failed", t);
        }
    }

    public int configure(MemorySegment contextPtr, MemorySegment descHeaderPtr) {
        try {
            return (int) ffxConfigure.invokeExact(
                    contextPtr == null ? MemorySegment.NULL : contextPtr,
                    descHeaderPtr
            );
        } catch (Throwable t) {
            throw new IllegalStateException("ffxConfigure invocation failed", t);
        }
    }

    public int query(MemorySegment contextPtr, MemorySegment descHeaderPtr) {
        try {
            return (int) ffxQuery.invokeExact(
                    contextPtr == null ? MemorySegment.NULL : contextPtr,
                    descHeaderPtr
            );
        } catch (Throwable t) {
            throw new IllegalStateException("ffxQuery invocation failed", t);
        }
    }

    public int dispatch(MemorySegment contextPtr, MemorySegment descHeaderPtr) {
        try {
            return (int) ffxDispatch.invokeExact(contextPtr, descHeaderPtr);
        } catch (Throwable t) {
            throw new IllegalStateException("ffxDispatch invocation failed", t);
        }
    }

    @Override
    public void close() {
        if (libraryArena.scope().isAlive()) {
            libraryArena.close();
        }
    }
}
