package me.cortex.voxy.common.util;

import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The raw memory calls of the LOD core (allocate, free, read, write, wrap an address in a ByteBuffer). On the client they go to LWJGL's
 * MemoryUtil exactly as before (memory the game's LWJGL allocator handed out must be freed by it). A dedicated server has no LWJGL, so there
 * the same calls use sun.misc.Unsafe, the way MemoryUtil itself does them. Each side only ever loads one of the two nested classes.
 */
public final class Mem {
    private Mem() {}

    public static final boolean LWJGL = hasLwjgl();

    /**
     * LWJGL only in the game client: a dedicated server may still have LWJGL's classes on its class path (the dev server does) but never its
     * native library, so MemoryUtil would fail there on first use.
     */
    private static boolean hasLwjgl() {
        if (Boolean.getBoolean("noviux.noLwjglMemory")) return false; // forces the server path, for tests
        try {
            if (!net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()) return false;
        } catch (Throwable t) {
            // outside Forge (unit tests): decide by the classes alone
        }
        try {
            Class.forName("org.lwjgl.system.MemoryUtil", false, Mem.class.getClassLoader());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static long nmemAlloc(long size) { return LWJGL ? Lw.nmemAlloc(size) : Raw.alloc(size); }
    public static void nmemFree(long address) { if (LWJGL) Lw.nmemFree(address); else Raw.free(address); }
    public static ByteBuffer memAlloc(int size) { return LWJGL ? Lw.memAlloc(size) : Raw.wrap(Raw.alloc(Math.max(1, size)), size); }
    public static void memFree(ByteBuffer buffer) { if (buffer == null) return; if (LWJGL) Lw.memFree(buffer); else Raw.free(Raw.address(buffer)); }
    public static void memSet(long address, int value, long bytes) { if (LWJGL) Lw.memSet(address, value, bytes); else Raw.U.setMemory(address, bytes, (byte) value); }
    public static ByteBuffer memByteBuffer(long address, int capacity) { return LWJGL ? Lw.memByteBuffer(address, capacity) : Raw.wrap(address, capacity); }
    public static long memAddress(ByteBuffer buffer) { return LWJGL ? Lw.memAddress(buffer) : Raw.address(buffer) + buffer.position(); }
    public static void memCopy(long src, long dst, long bytes) { Raw.U.copyMemory(src, dst, bytes); }
    /** copies src's remaining bytes to dst's position, like MemoryUtil.memCopy(ByteBuffer, ByteBuffer) */
    public static void memCopy(ByteBuffer src, ByteBuffer dst) { memCopy(memAddress(src), memAddress(dst), src.remaining()); }

    // plain reads and writes are the same on both sides (MemoryUtil does exactly this)
    public static long memGetLong(long address) { return Raw.U.getLong(address); }
    public static void memPutLong(long address, long value) { Raw.U.putLong(address, value); }
    public static int memGetInt(long address) { return Raw.U.getInt(address); }
    public static void memPutInt(long address, int value) { Raw.U.putInt(address, value); }
    public static short memGetShort(long address) { return Raw.U.getShort(address); }
    public static void memPutShort(long address, short value) { Raw.U.putShort(address, value); }
    public static byte memGetByte(long address) { return Raw.U.getByte(address); }
    public static void memPutByte(long address, byte value) { Raw.U.putByte(address, value); }

    /** only loaded on the client */
    private static final class Lw {
        static long nmemAlloc(long size) { return org.lwjgl.system.MemoryUtil.nmemAlloc(size); }
        static void nmemFree(long address) { org.lwjgl.system.MemoryUtil.nmemFree(address); }
        static ByteBuffer memAlloc(int size) { return org.lwjgl.system.MemoryUtil.memAlloc(size); }
        static void memFree(ByteBuffer buffer) { org.lwjgl.system.MemoryUtil.memFree(buffer); }
        static void memSet(long address, int value, long bytes) { org.lwjgl.system.MemoryUtil.memSet(address, value, bytes); }
        static ByteBuffer memByteBuffer(long address, int capacity) { return org.lwjgl.system.MemoryUtil.memByteBuffer(address, capacity); }
        static long memAddress(ByteBuffer buffer) { return org.lwjgl.system.MemoryUtil.memAddress(buffer); }
    }

    /** Unsafe: always used for reads and writes, and for allocation where LWJGL is missing */
    static final class Raw {
        static final Unsafe U;
        private static final Class<?> DIRECT;
        private static final long ADDRESS, CAPACITY, LIMIT, MARK;
        static {
            try {
                Field f = Unsafe.class.getDeclaredField("theUnsafe");
                f.setAccessible(true);
                U = (Unsafe) f.get(null);
                DIRECT = ByteBuffer.allocateDirect(0).getClass();
                ADDRESS = U.objectFieldOffset(Buffer.class.getDeclaredField("address"));
                CAPACITY = U.objectFieldOffset(Buffer.class.getDeclaredField("capacity"));
                LIMIT = U.objectFieldOffset(Buffer.class.getDeclaredField("limit"));
                MARK = U.objectFieldOffset(Buffer.class.getDeclaredField("mark"));
            } catch (Exception e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        static long alloc(long size) {
            long address = U.allocateMemory(Math.max(1L, size));
            if (address == 0L) throw new OutOfMemoryError("Could not allocate " + size + " bytes");
            return address;
        }

        static void free(long address) {
            if (address != 0L) U.freeMemory(address);
        }

        /** a direct ByteBuffer over memory this code owns (not freed by the GC), native byte order like LWJGL's */
        static ByteBuffer wrap(long address, int capacity) {
            try {
                ByteBuffer buffer = (ByteBuffer) U.allocateInstance(DIRECT);
                U.putLong(buffer, ADDRESS, address);
                U.putInt(buffer, CAPACITY, capacity);
                U.putInt(buffer, LIMIT, capacity);
                U.putInt(buffer, MARK, -1);
                return buffer.order(ByteOrder.nativeOrder());
            } catch (InstantiationException e) {
                throw new IllegalStateException(e);
            }
        }

        static long address(ByteBuffer buffer) {
            return U.getLong(buffer, ADDRESS);
        }
    }
}
