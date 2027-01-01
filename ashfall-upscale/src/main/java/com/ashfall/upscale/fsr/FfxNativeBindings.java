package com.ashfall.upscale.fsr;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Pure Java 25 FFM ({@code java.lang.foreign.Linker}) bindings for AMD FidelityFX SDK 2.x Vulkan
 * ({@code amd_fidelityfx_loader_vk.dll} from SDK 2.4, unpacked by {@link FfxNativeInstaller}).
 *
 * <p>The loader brings FSR 4.1.2 itself, so FSR 4 does not depend on the Adrenalin driver toggle, which
 * only covers DirectX 12 games on AMD's list. If the driver offers a newer FSR 4, the loader picks that.
 */
public final class FfxNativeBindings {

    private static final Logger LOGGER = LoggerFactory.getLogger("Ashfall Upscale");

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

    private final String loadedFrom;
    private final MethodHandle ffxCreateContext;
    private final MethodHandle ffxDestroyContext;
    private final MethodHandle ffxConfigure;
    private final MethodHandle ffxQuery;
    private final MethodHandle ffxDispatch;

    private FfxNativeBindings(
            String loadedFrom,
            MethodHandle ffxCreateContext,
            MethodHandle ffxDestroyContext,
            MethodHandle ffxConfigure,
            MethodHandle ffxQuery,
            MethodHandle ffxDispatch
    ) {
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
                ? List.of("amd_fidelityfx_loader_vk.dll", "amd_fidelityfx_vk.dll")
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

    // The library stays loaded until the game exits: GPU work and deferred context destruction may still
    // call into it after the upscaler itself was closed.
    private static Optional<FfxNativeBindings> loadFromPath(Path path) {
        try {
            SymbolLookup lookup = SymbolLookup.libraryLookup(path, Arena.global());
            return Optional.of(bindSymbols(path.toAbsolutePath().toString(), lookup));
        } catch (Throwable t) {
            LOGGER.error("Could not load the AMD FSR library {}", path, t);
            return Optional.empty();
        }
    }

    private static Optional<FfxNativeBindings> loadFromSystemName(String libName) {
        try {
            return Optional.of(bindSymbols(libName, SymbolLookup.libraryLookup(libName, Arena.global())));
        } catch (Throwable t) {
            LOGGER.debug("{} is not on the system library path", libName);
            return Optional.empty();
        }
    }

    static FfxNativeBindings bindSymbols(String origin, SymbolLookup lookup) {
        Linker linker = Linker.nativeLinker();
        MethodHandle create = linker.downcallHandle(require(lookup, "ffxCreateContext"), DESC_CREATE_CONTEXT);
        MethodHandle destroy = linker.downcallHandle(require(lookup, "ffxDestroyContext"), DESC_DESTROY_CONTEXT);
        MethodHandle configure = linker.downcallHandle(require(lookup, "ffxConfigure"), DESC_CONFIGURE);
        MethodHandle query = linker.downcallHandle(require(lookup, "ffxQuery"), DESC_QUERY);
        MethodHandle dispatch = linker.downcallHandle(require(lookup, "ffxDispatch"), DESC_DISPATCH);
        return new FfxNativeBindings(origin, create, destroy, configure, query, dispatch);
    }

    /** A native {@code void (uint32_t type, const wchar_t* message)} that passes the text on. */
    static MemorySegment messageCallback(Consumer<String> receiver, Arena arena) {
        try {
            MethodHandle handle = MethodHandles.lookup().findStatic(FfxNativeBindings.class, "onMessage",
                    MethodType.methodType(void.class, Consumer.class, int.class, MemorySegment.class));
            return Linker.nativeLinker().upcallStub(handle.bindTo(receiver),
                    FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT, ValueLayout.ADDRESS), arena);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void onMessage(Consumer<String> receiver, int type, MemorySegment text) {
        try {
            // wchar_t is UTF-16 on Windows, the only platform AMD ships this library for
            receiver.accept(text.reinterpret(8192).getString(0L, StandardCharsets.UTF_16LE));
        } catch (Throwable t) {
            // An exception must never reach native code, it would end the game
            LOGGER.debug("Unreadable message from AMD FSR", t);
        }
    }

    private static MemorySegment require(SymbolLookup lookup, String symbol) {
        return lookup.find(symbol).orElseThrow(() -> new UnsatisfiedLinkError("Missing FFX symbol: " + symbol));
    }

    // invokeExact compares static types. A conditional expression as its argument counts as Object and makes
    // every call fail, so arguments have to be plain MemorySegment variables.
    private static MemorySegment orNull(MemorySegment segment) {
        return segment == null ? MemorySegment.NULL : segment;
    }

    public String loadedFrom() {
        return loadedFrom;
    }

    public int createContext(MemorySegment contextOutPtr, MemorySegment descHeaderPtr, MemorySegment memCallbacksPtr) {
        MemorySegment callbacks = orNull(memCallbacksPtr);
        try {
            return (int) ffxCreateContext.invokeExact(
                    contextOutPtr,
                    descHeaderPtr,
                    callbacks
            );
        } catch (Throwable t) {
            throw new IllegalStateException("ffxCreateContext invocation failed", t);
        }
    }

    public int destroyContext(MemorySegment contextPtr, MemorySegment memCallbacksPtr) {
        MemorySegment callbacks = orNull(memCallbacksPtr);
        try {
            return (int) ffxDestroyContext.invokeExact(
                    contextPtr,
                    callbacks
            );
        } catch (Throwable t) {
            throw new IllegalStateException("ffxDestroyContext invocation failed", t);
        }
    }

    public int configure(MemorySegment contextPtr, MemorySegment descHeaderPtr) {
        MemorySegment context = orNull(contextPtr);
        try {
            return (int) ffxConfigure.invokeExact(
                    context,
                    descHeaderPtr
            );
        } catch (Throwable t) {
            throw new IllegalStateException("ffxConfigure invocation failed", t);
        }
    }

    public int query(MemorySegment contextPtr, MemorySegment descHeaderPtr) {
        MemorySegment context = orNull(contextPtr);
        try {
            return (int) ffxQuery.invokeExact(
                    context,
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
}
