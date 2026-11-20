package me.cortex.voxy.client.core.model;

import me.cortex.voxy.common.util.MemoryBuffer;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MipGenFiveLevelTest {

    @Test
    void generatesAllFiveMipLevelsIncluding1x1AndRespectsBufferBound() {
        final int solidRgba = 0xFF336699;
        int[] colours = new int[16 * 16];
        int[] depth = new int[16 * 16];
        Arrays.fill(colours, solidRgba);
        Arrays.fill(depth, 0x00FFFF01);

        ColourDepthTextureData[] faces = new ColourDepthTextureData[6];
        for (int i = 0; i < 6; i++) {
            faces[i] = new ColourDepthTextureData(colours, depth, 16, 16);
        }

        // Level sizes: 6144 (48x32) + 1536 (24x16) + 384 (12x8) + 96 (6x4) + 24 (3x2) = 8184 bytes
        final int expectedBytes = 8184;
        final int sentinelBytes = 64;
        MemoryBuffer buf = new MemoryBuffer(expectedBytes + sentinelBytes).zero();
        try {
            for (int i = 0; i < sentinelBytes; i++) {
                MemoryUtil.memPutByte(buf.address + expectedBytes + i, (byte) 0xA5);
            }

            MipGen.putTextures(false, faces, buf);

            // Level 0 (48x32 = 1536 px)
            assertEquals(solidRgba, MemoryUtil.memGetInt(buf.address));
            // Level 4 (3x2 = 6 px at offset 8160..8180) -> true 1x1 mip per face
            int level4Offset = 6144 + 1536 + 384 + 96;
            assertEquals(8160, level4Offset);
            for (int p = 0; p < 6; p++) {
                assertEquals(solidRgba, MemoryUtil.memGetInt(buf.address + level4Offset + p * 4L), "Mip level 4 texel " + p + " missing");
            }

            // Ensure no buffer overrun past 8184 bytes
            for (int i = 0; i < sentinelBytes; i++) {
                assertEquals((byte) 0xA5, MemoryUtil.memGetByte(buf.address + expectedBytes + i), "Overrun at +" + i);
            }
        } finally {
            buf.free();
        }
    }
}
