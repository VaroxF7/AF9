package me.cortex.voxy.common.config.storage.other;

import me.cortex.voxy.common.config.ConfigBuildCtx;
import me.cortex.voxy.common.config.compressors.CompressorConfig;
import me.cortex.voxy.common.config.compressors.StorageCompressor;
import me.cortex.voxy.common.config.storage.StorageBackend;
import me.cortex.voxy.common.util.MemoryBuffer;

//Compresses the section data
public class CompressionStorageAdaptor extends DelegatingStorageAdaptor {
    private final StorageCompressor compressor;
    public CompressionStorageAdaptor(StorageCompressor compressor, StorageBackend delegate) {
        super(delegate);
        this.compressor = compressor;
    }


    //TODO: figure out a nicer way w.r.t scratch buffer shit
    @Override
    public MemoryBuffer getSectionData(long key, MemoryBuffer scratch) {
        var data = this.delegate.getSectionData(key, scratch);
        if (data == null) {
            return null;
        }
        return this.compressor.decompress(data);
    }

    @Override
    public void setSectionData(long key, MemoryBuffer data) {
        var cdata = this.compressor.compress(data);
        this.delegate.setSectionData(key, cdata);
        //Note that the data isnt freed (data cache in the compressors are used)
    }

    @Override
    public void close() {
        this.compressor.close();
        super.close();
    }

    public static class Config extends DelegateStorageConfig {
        public CompressorConfig compressor;

        @Override
        public StorageBackend build(ConfigBuildCtx ctx) {
            return new CompressionStorageAdaptor(this.upgraded().build(ctx), this.delegate.build(ctx));
        }

        /**
         * Noviux: a store configured with plain zstd is written in the packed form from now on (the packed compressor reads the plain frames already in the database too);
         * config.json is not touched. -Dnoviux.packedSections=false keeps the plain form, for a database that an older Noviux must read again.
         */
        private CompressorConfig upgraded() {
            if (this.compressor instanceof me.cortex.voxy.common.config.compressors.ZSTDCompressor.Config plain
                    && !"false".equalsIgnoreCase(System.getProperty("noviux.packedSections"))) {
                var packed = new me.cortex.voxy.common.config.compressors.PackedZSTDCompressor.Config();
                packed.compressionLevel = Math.max(plain.compressionLevel, packed.compressionLevel);
                return packed;
            }
            return this.compressor;
        }

        public static String getConfigTypeName() {
            return "CompressionAdaptor";
        }
    }
}
