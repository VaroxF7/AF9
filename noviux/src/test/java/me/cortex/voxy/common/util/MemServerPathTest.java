package me.cortex.voxy.common.util;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The dedicated-server path of {@link Mem} (no LWJGL): Unsafe allocation and direct ByteBuffers over raw addresses. */
class MemServerPathTest {
    @Test
    void wrapReadsAndWritesTheSameMemory() {
        long address = Mem.Raw.alloc(64);
        try {
            ByteBuffer buffer = Mem.Raw.wrap(address, 64);
            assertEquals(64, buffer.capacity());
            assertEquals(64, buffer.limit());
            assertEquals(ByteOrder.nativeOrder(), buffer.order());
            assertEquals(address, Mem.Raw.address(buffer));
            Mem.memPutLong(address + 8, 0x1122334455667788L);
            assertEquals(0x1122334455667788L, buffer.getLong(8));
            buffer.putInt(20, 12345);
            assertEquals(12345, Mem.memGetInt(address + 20));
            buffer.position(16);
            assertEquals(address + 16, Mem.Raw.address(buffer) + buffer.position());
        } finally {
            Mem.Raw.free(address);
        }
    }

    @Test
    void copyBetweenBuffers() {
        long a = Mem.Raw.alloc(16), b = Mem.Raw.alloc(16);
        try {
            ByteBuffer src = Mem.Raw.wrap(a, 16), dst = Mem.Raw.wrap(b, 16);
            for (int i = 0; i < 16; i++) src.put(i, (byte) i);
            Mem.memCopy(a, b, 16);
            for (int i = 0; i < 16; i++) assertEquals((byte) i, dst.get(i));
        } finally {
            Mem.Raw.free(a);
            Mem.Raw.free(b);
        }
    }
}
