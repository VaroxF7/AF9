package me.cortex.voxy.common.config.compressors;

import me.cortex.voxy.common.config.ConfigBuildCtx;
import me.cortex.voxy.common.config.section.SectionSerializationStorage;
import me.cortex.voxy.common.util.MemoryBuffer;
import me.cortex.voxy.common.util.ResizingThreadLocalMemoryBuffer;

import com.github.luben.zstd.Zstd;
import org.lwjgl.system.MemoryUtil;

public class ZSTDCompressor implements StorageCompressor {
    private static final ResizingThreadLocalMemoryBuffer SCRATCH = new ResizingThreadLocalMemoryBuffer(SectionSerializationStorage.BIGGEST_SERIALIZED_SECTION_SIZE + 1024);

    private final int level;

    public ZSTDCompressor(int level) {
        this.level = level;
    }

    @Override
    public MemoryBuffer compress(MemoryBuffer saveData) {
        var compressedData = SCRATCH.get((int) Zstd.compressBound(saveData.size)).createUntrackedUnfreeableReference();
        var dst = MemoryUtil.memByteBuffer(compressedData.address, (int) compressedData.size);
        var src = MemoryUtil.memByteBuffer(saveData.address, (int) saveData.size);
        long compressedSize = Zstd.compressDirectByteBuffer(dst, 0, dst.capacity(), src, 0, src.capacity(), this.level);
        if (Zstd.isError(compressedSize)) throw new IllegalStateException("zstd compress failed: " + Zstd.getErrorName(compressedSize));
        return compressedData.subSize(compressedSize);
    }

    @Override
    public MemoryBuffer decompress(MemoryBuffer saveData) {
        var decompressed = SCRATCH.get().createUntrackedUnfreeableReference();
        var dst = MemoryUtil.memByteBuffer(decompressed.address, (int) decompressed.size);
        var src = MemoryUtil.memByteBuffer(saveData.address, (int) saveData.size);
        long size = Zstd.decompressDirectByteBuffer(dst, 0, dst.capacity(), src, 0, src.capacity());
        if (Zstd.isError(size)) throw new IllegalStateException("zstd decompress failed: " + Zstd.getErrorName(size));
        return decompressed.subSize(size);
    }

    @Override
    public void close() {

    }

    public static class Config extends CompressorConfig {
        public int compressionLevel;

        @Override
        public StorageCompressor build(ConfigBuildCtx ctx) {
            return new ZSTDCompressor(this.compressionLevel);
        }

        public static String getConfigTypeName() {
            return "ZSTD";
        }
    }
}
