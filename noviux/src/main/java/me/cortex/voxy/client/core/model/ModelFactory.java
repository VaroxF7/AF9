package me.cortex.voxy.client.core.model;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.GlTexture;
import me.cortex.voxy.client.core.model.bakery.SoftwareModelTextureBakery;
import me.cortex.voxy.client.core.rendering.util.UploadStream;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.util.MemoryBuffer;
import me.cortex.voxy.common.util.Pair;
import me.cortex.voxy.common.world.other.Mapper;
import net.minecraft.client.Minecraft;
import me.cortex.voxy.client.compat.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.locks.ReentrantLock;

import static me.cortex.voxy.client.core.model.ModelStore.MODEL_SIZE;
import static org.lwjgl.opengl.ARBDirectStateAccess.nglTextureSubImage2D;
import static org.lwjgl.opengl.GL11.*;

//Manages the storage and updating of model states, textures and colours

//Also has a fast long[] based metadata lookup for when the terrain mesher needs to look up the face occlusion data

//TODO: support more than 65535 states, what should actually happen is a blockstate is registered, the model data is generated, then compared
// to all other models already loaded, if it is a duplicate, create a mapping from the id to the already loaded id, this will help with meshing aswell
// as leaves and such will be able to be merged



//TODO: NOTE!!! is it worth even uploading as a 16x16 texture, since automatic lod selection... doing 8x8 textures might be perfectly ok!!!
// this _quarters_ the memory requirements for the texture atlas!!! WHICH IS HUGE saving
public class ModelFactory {
    public static final int MODEL_TEXTURE_SIZE = 16;
    public static final int LAYERS = Integer.numberOfTrailingZeros(MODEL_TEXTURE_SIZE);

    //TODO: replace the fluid BlockState with a client model id integer of the fluidState, requires looking up
    // the fluid state in the mipper
    private record ModelEntry(ColourDepthTextureData down, ColourDepthTextureData up, ColourDepthTextureData north, ColourDepthTextureData south, ColourDepthTextureData west, ColourDepthTextureData east, int fluidBlockStateId, int tintingColour) {
        public ModelEntry(ColourDepthTextureData[] textures, int fluidBlockStateId, int tintingColour) {
            this(textures[0], textures[1], textures[2], textures[3], textures[4], textures[5], fluidBlockStateId, tintingColour);
        }
    }

    private final Biome DEFAULT_BIOME = Minecraft.getInstance().level.registryAccess().registryOrThrow(Registries.BIOME).get(Biomes.PLAINS);

    public final SoftwareModelTextureBakery bakery2;
    private final long bakeScratchBuffer = MemoryUtil.nmemAlloc(MODEL_TEXTURE_SIZE*MODEL_TEXTURE_SIZE*8*6);


    //Model data might also contain a constant colour if the colour resolver produces a constant colour, this saves space in the
    // section buffer reverse indexing

    //model data also contains if a face should be randomly rotated,flipped etc to get rid of moire effect
    // this would be done in the fragment shader

    //The Meta-cache contains critical information needed for meshing, colour provider bit, per-face = is empty, has alpha, is solid, full width, full height
    // alpha means that some pixels have alpha values and belong in the translucent rendering layer,
    // is empty means that the face is air/shouldent be rendered as there is nothing there
    // is solid means that every pixel is fully opaque
    // full width, height, is if the blockmodel dimentions occupy a full block, e.g. comparator, some faces do some dont and some only in a specific axis

    //FIXME: the issue is e.g. leaves are translucent but the alpha value is used to colour the leaves, so a block can have alpha but still be only made up of transparent or opaque pixels
    // will need to find a way to send this info to the shader via the material, if it is in the opaque phase render as transparent with blending shiz

    //TODO: ADD an occlusion mask that can be queried (16x16 pixels takes up 4 longs) this mask shows what pixels are exactly occluded at the edge of the block
    // so that full block occlusion can work nicely


    //TODO: what might work maybe, is that all the transparent pixels should be set to the average of the other pixels
    // that way the block is always "fully occluding" (if the block model doesnt cover the entire thing), maybe
    // this has some issues with quad merging
    //TODO: ACTUALLY, full out all the transparent pixels that are _within_ the bounding box of the model
    // this will mean that when quad merging and rendering, the transparent pixels of the block where there shouldent be
    // might still work???

    // this has an issue with scaffolding i believe tho, so maybe make it a probability to render??? idk
    private final long[] metadataCache;
    private final int[] fluidStateLUT;

    //Provides a map from id -> model id as multiple ids might have the same internal model id
    private final int[] idMappings;
    private final Object2IntOpenHashMap<ModelEntry> modelTexture2id = new Object2IntOpenHashMap<>();

    //Contains the set of all block ids that are currently inflight/being baked
    // this is required due to "async" nature of gpu feedback
    private final IntOpenHashSet blockStatesInFlight = new IntOpenHashSet();
    private final ReentrantLock blockStatesInFlightLock = new ReentrantLock();

    private final List<Biome> biomes = new ArrayList<>();
    private record ModelBlockStatePair(int model, BlockState state) {}
    private final List<ModelBlockStatePair> modelsRequiringBiomeColours = new ArrayList<>();

    private final Mapper mapper;
    private final ModelStore storage;

    private final ConcurrentLinkedDeque<BlockBake> bakeQueue = new ConcurrentLinkedDeque<>();

    private final ConcurrentLinkedDeque<ResultUploader> uploadResults = new ConcurrentLinkedDeque<>();

    private Object2IntMap<BlockState> customBlockStateIdMapping;
    private final boolean rasterUV;

    //TODO: NOTE!!! is it worth even uploading as a 16x16 texture, since automatic lod selection... doing 8x8 textures might be perfectly ok!!!
    // this _quarters_ the memory requirements for the texture atlas!!! WHICH IS HUGE saving
    public ModelFactory(Mapper mapper, ModelStore storage) {
        this.mapper = mapper;
        this.storage = storage;
        this.bakery2 = new SoftwareModelTextureBakery();
        this.bakery2.setupTexture();

        this.rasterUV = false;

        this.metadataCache = new long[1<<16];
        this.fluidStateLUT = new int[1<<16];
        this.idMappings = new int[1<<20];//Max of 1 million blockstates mapping to 65k model states
        Arrays.fill(this.idMappings, -1);
        Arrays.fill(this.fluidStateLUT, -1);

        this.modelTexture2id.defaultReturnValue(-1);
        this.addEntry(0);//Add air as the first entry
    }

    public void setCustomBlockStateMapping(Object2IntMap<BlockState> mapping) {
        this.customBlockStateIdMapping = mapping;
    }

    private static final record BlockBake(int blockId, BlockState state, int pillarPx) {
    }

    private static volatile java.lang.reflect.Field stairSupplierField;
    private static volatile boolean stairSupplierFieldLooked;

    /**
     * Stairs are baked as a cube of their base block (cheap, and the per-face LOD format cannot draw a stair shape anyway).
     * Forge's supplier constructor (used by nearly every modded stair) leaves the vanilla fields {@code base}/{@code baseState} on AIR and keeps the real base in
     * {@code stateSupplier}; reading only the vanilla field turned every modded stair into air (invisible in the LOD). Falls back to the stair's own model
     * when no usable base state can be found.
     */
    private static BlockState stairBaseBlockState(StairBlock sb, BlockState stair) {
        BlockState base = null;
        try {
            if (!stairSupplierFieldLooked) {
                try {
                    var f = StairBlock.class.getDeclaredField("stateSupplier");
                    f.setAccessible(true);
                    stairSupplierField = f;
                } catch (Throwable ignored) {
                }
                stairSupplierFieldLooked = true;
            }
            var f = stairSupplierField;
            if (f != null && f.get(sb) instanceof java.util.function.Supplier<?> sup && sup.get() instanceof BlockState bs) base = bs;
        } catch (Throwable ignored) {
        }
        if (base == null || base.isAir()) {
            try {
                base = (BlockState) net.minecraftforge.fml.util.ObfuscationReflectionHelper.getPrivateValue(StairBlock.class, sb, "f_56859_");
            } catch (Throwable ignored) {
            }
        }
        if (base == null || base.isAir()) return stair;//bake the stair model itself
        return base.getBlock().withPropertiesOf(stair);
    }

    public boolean addEntry(int blockId) {
        if (this.idMappings[blockId] != -1) {
            return false;
        }



        var blockState = this.mapper.getBlockStateFromBlockId(blockId);
        if (blockState.getBlock() instanceof StairBlock sb) {
            blockState = stairBaseBlockState(sb, blockState);
        }

        var originalState = blockState;
        blockState = me.cortex.voxy.forge.ModCompat.mapForBake(blockState);
        int pillarPx = me.cortex.voxy.forge.ModCompat.pillarPixels(originalState);//models that depend on the world (Dynamic Trees ...) cannot be baked from the state alone

        //We do this first so that it is always guarenteed that fluid models are ordered before the block models

        //Before we enqueue the baking of this blockstate, we must check if it has a fluid state associated with it
        // if it does, we must ensure that it is (effectivly) baked BEFORE we bake this blockstate
        boolean isFluid = blockState.getBlock() instanceof LiquidBlock;
        if ((!isFluid) && (!blockState.getFluidState().isEmpty())) {
            //Insert into the fluid LUT
            var fluidState = blockState.getFluidState().createLegacyBlock();

            int fluidStateId = this.mapper.getIdForBlockState(fluidState);

            if (this.idMappings[fluidStateId] == -1) {
                //Dont have to check for inflight as that is done recursively :p

                //This is a hack but does work :tm: due to how the download stream is setup
                // it should enforce that the fluid state is processed before our blockstate
                addEntry(fluidStateId);
            }
        }

        //We are (probably) going to be baking the block id
        // check that it is currently not inflight, if it is, return as its already being baked
        // else add it to the flight as it is going to be baked
        this.blockStatesInFlightLock.lock();
        try {
            if (!this.blockStatesInFlight.add(blockId)) {
                //Block baking is already in-flight
                return false;
            }

            VarHandle.loadLoadFence();

            //We must do this in here as otherwise there is a race condition, the order in which blocks are added to the
            // blockStatesInFlight must be the the oder they are added to the bake queue

            //We need to get it twice cause of threading
            if (this.idMappings[blockId] != -1) {
                return false;
            }
            this.bakeQueue.add(new BlockBake(blockId, blockState, pillarPx));
            return true;

        } finally {
            this.blockStatesInFlightLock.unlock();
        }
    }

    private boolean processModelResult() {
        var bake = this.bakeQueue.poll();
        if (bake == null) return false;
        ColourDepthTextureData[] textureData = new ColourDepthTextureData[6];

        int flags = this.bakery2.renderToOutput(bake.state, this.bakeScratchBuffer, this.rasterUV, bake.pillarPx);


        {//Create texture data
            long ptr = this.bakeScratchBuffer;
            //long ptr = result.rawData.address;
            final int FACE_SIZE = MODEL_TEXTURE_SIZE * MODEL_TEXTURE_SIZE;
            for (int face = 0; face < 6; face++) {
                long faceDataPtr = ptr + (FACE_SIZE * 4) * face * 2;
                int[] colour = new int[FACE_SIZE];
                int[] depth = new int[FACE_SIZE];

                //Copy out colour
                for (int i = 0; i < FACE_SIZE; i++) {
                    ////De-interpolate results
                    //colour[i] = MemoryUtil.memGetInt(faceDataPtr + (i * 4 * 2));
                    //depth[i] = MemoryUtil.memGetInt(faceDataPtr + (i * 4 * 2) + 4);

                    long value = MemoryUtil.memGetLong(faceDataPtr+i*8);
                    colour[i] = (int)value;
                    depth[i] = (int) (value>>>32);
                }
                textureData[face] = new ColourDepthTextureData(colour, depth, MODEL_TEXTURE_SIZE, MODEL_TEXTURE_SIZE);
            }
        }


        boolean hasDarkenedTextures = (flags&2)!=0;
        boolean isShaded = (flags&1)!=0;
        ChunkSectionLayer layer = null;
        if (layer==null && (flags&4)!=0) {
            //we do an extra check here to be sure texture is translucent

            //TODO: check this is right
            boolean anyTranslucent = false;
            for (var face : textureData) {
                anyTranslucent|=TextureUtils.hasTranslucentPixel(face);
                if (anyTranslucent) break;
            }
            if (anyTranslucent) {
                layer = ChunkSectionLayer.TRANSLUCENT;
            } else {
                boolean solid = true;
                for (var face : textureData) {
                    solid&=TextureUtils.isSolidWhereDrawn(face);
                    if (!solid) break;
                }
                if (solid) {
                    layer = ChunkSectionLayer.SOLID;
                } else {
                    layer = ChunkSectionLayer.CUTOUT;
                }
            }
        }
        if (layer==null && (flags&8)!=0) {
            layer = ChunkSectionLayer.CUTOUT;
        }
        if (bake.state.is(BlockTags.LEAVES)) {
            layer = ChunkSectionLayer.SOLID;
        }
        //local port: ice is a translucent full cube; as a second unsorted translucent layer over water (and over other LOD levels) it gave stripes, doubled
        // patches and a flat blue look. Baked solid it shows its texture, lights like terrain under shader packs and cannot overlap.
        //Without a shader pack ice stays translucent like the normal ice block (Janne: transparency must match vanilla); the water layer under it is not meshed
        // (RenderDataFactory.fluidFaceHiddenBy) so the old double layer cannot happen. With a pack it stays solid (the pack's own distant-water handling).
        if (bake.state.is(net.minecraft.world.level.block.Blocks.ICE) && me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled()) {
            layer = ChunkSectionLayer.SOLID;
        }
        if (layer == null) {
            layer = ChunkSectionLayer.SOLID;
        }


        //Vanilla ice is seen over the water layer under it, which the LOD does not draw (a second translucent layer gave overlap artifacts), so on its own the LOD ice
        // looked far too transparent: take 55% of the see-through part away, roughly the ice+water result of the normal terrain.
        if (layer == ChunkSectionLayer.TRANSLUCENT && bake.state.is(net.minecraft.world.level.block.Blocks.ICE)) {
            for (int f = 0; f < textureData.length; f++) {
                var src = textureData[f];
                int[] c = src.colour().clone();
                for (int i = 0; i < c.length; i++) {
                    int a = (c[i] >>> 24) & 0xFF;
                    if (a == 0) continue;
                    int na = 255 - (int) ((255 - a) * 0.45f);
                    c[i] = (c[i] & 0x00FFFFFF) | (na << 24);
                }
                textureData[f] = new ColourDepthTextureData(c, src.depth(), src.width(), src.height());
            }
        }
        //Oil-like fluids (GTCEu oil, other modded dark liquids): the real texture is pure black at ~97% alpha. As a translucent LOD layer it blended with the sea
        // behind it and the lighting/fog washed it out to a flat grey pillar. Bake it opaque (solid layer, so it takes the same lighting as terrain) with a dark
        // brown-black base and a faint per-pixel sheen, which is how oil reads in the near world.
        if (bake.state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock
                && !bake.state.is(net.minecraft.world.level.block.Blocks.WATER) && !bake.state.is(net.minecraft.world.level.block.Blocks.LAVA)
                && isDarkFluid(textureData)) {
            layer = ChunkSectionLayer.SOLID;
            for (int f = 0; f < textureData.length; f++) {
                var src = textureData[f];
                int[] c = src.colour().clone();
                for (int i = 0; i < c.length; i++) {
                    if (((c[i] >>> 24) & 0xFF) == 0) continue;
                    int h = (i * 0x9E3779B1) >>> 28;//0..15, deterministic sheen
                    int r = Math.max((c[i] >> 16) & 0xFF, 24 + h);
                    int g = Math.max((c[i] >> 8) & 0xFF, 20 + h);
                    int b = Math.max(c[i] & 0xFF, 17 + (h >> 1));
                    c[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
                textureData[f] = new ColourDepthTextureData(c, src.depth(), src.width(), src.height());
            }
        }
        var bakeResult = this.processTextureBakeResult(bake.blockId, bake.state, textureData, isShaded, hasDarkenedTextures, layer);
        if (bakeResult!=null) {
            this.uploadResults.add(bakeResult);
        }
        return !this.bakeQueue.isEmpty();
    }

    /** true when every drawn pixel of the fluid texture is near black (average channel below 40) */
    private static boolean isDarkFluid(ColourDepthTextureData[] textureData) {
        long sum = 0; long n = 0;
        for (var face : textureData) {
            for (int c : face.colour()) {
                if (((c >>> 24) & 0xFF) == 0) continue;
                sum += ((c >> 16) & 0xFF) + ((c >> 8) & 0xFF) + (c & 0xFF);
                n += 3;
            }
        }
        return n > 0 && sum / n < 40;
    }

    private final ConcurrentLinkedDeque<Mapper.BiomeEntry> biomeQueue = new ConcurrentLinkedDeque<>();
    public void addBiome(Mapper.BiomeEntry biome) {
        this.biomeQueue.add(biome);
    }

    public boolean processAllThings() {
        var biomeEntry = this.biomeQueue.poll();
        while (biomeEntry != null) {
            var biomeRegistry = Minecraft.getInstance().level.registryAccess().registryOrThrow(Registries.BIOME);
            var mcbiomeEntry = biomeRegistry.getHolder(ResourceKey.create(Registries.BIOME, new ResourceLocation(biomeEntry.biome)));
            if (!mcbiomeEntry.isPresent()) {
                Logger.warn("Could not find biome: " + biomeEntry.biome + " using default");
            }
            var res = this.addBiome0(biomeEntry.id, mcbiomeEntry.isPresent()?mcbiomeEntry.orElseThrow().value():DEFAULT_BIOME);
            if (res != null) {
                this.uploadResults.add(res);
            }
            biomeEntry = this.biomeQueue.poll();
        }

        while (this.processModelResult());
        return (this.blockStatesInFlight.size()!=0)||(!this.bakeQueue.isEmpty())||!this.biomeQueue.isEmpty();
    }

    public void processUploads() {
        var upload = this.uploadResults.poll();
        if (upload==null) return;

        glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
        glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
        glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        do {
            upload.upload(this.storage);
            upload.free();
            upload = this.uploadResults.poll();
        } while (upload != null);
        UploadStream.INSTANCE.commit();
    }

    private interface ResultUploader {
        void upload(ModelStore store);
        void free();
    }

    private static final class ModelBakeResultUpload implements ResultUploader {
        private final MemoryBuffer model = new MemoryBuffer(MODEL_SIZE).zero();
        private final MemoryBuffer texture;
        private final boolean hasMips;

        public int modelId = -1;

        public int biomeUploadIndex = -1;
        public @Nullable MemoryBuffer biomeUpload;

        private ModelBakeResultUpload(boolean useMips) {
            this.hasMips = useMips;
            this.texture = new MemoryBuffer((2L*3*(useMips?computeSizeWithMips(MODEL_TEXTURE_SIZE):MODEL_TEXTURE_SIZE*MODEL_TEXTURE_SIZE))*4);
        }

        public void upload(ModelStore store) {//Uploads and resets for reuse
            this.upload(store.modelBuffer, store.modelColourBuffer, store.atlasFor(this.modelId));
        }

        public void upload(GlBuffer modelBuffer, GlBuffer colourBuffer, GlTexture atlas) {//Uploads and resets for reuse
            this.model.cpyTo(UploadStream.INSTANCE.upload(modelBuffer, (long) this.modelId * MODEL_SIZE, MODEL_SIZE));
            if (this.biomeUploadIndex != -1) {
                this.biomeUpload.cpyTo(UploadStream.INSTANCE.upload(colourBuffer, this.biomeUploadIndex * 4L, this.biomeUpload.size));
                this.biomeUploadIndex = -1;
                this.biomeUpload.free();
                this.biomeUpload = null;
            }

            int X = (this.modelId&0xFF) * MODEL_TEXTURE_SIZE*3;
            int Y = ((this.modelId>>8)&0xFF) * MODEL_TEXTURE_SIZE*2;

            long cAddr = this.texture.address;
            for (int lvl = 0; lvl < (this.hasMips?LAYERS:1); lvl++) {
                nglTextureSubImage2D(atlas.id, lvl, X >> lvl, Y >> lvl, (MODEL_TEXTURE_SIZE*3) >> lvl, (MODEL_TEXTURE_SIZE*2) >> lvl, GL_RGBA, GL_UNSIGNED_BYTE, cAddr);
                cAddr += (MODEL_TEXTURE_SIZE*MODEL_TEXTURE_SIZE*3*2*4)>>(lvl<<1);
            }

            this.modelId = -1;
        }

        public void free() {
            this.model.free();
            this.texture.free();
            if (this.biomeUpload != null) {
                this.biomeUpload.free();
            }
        }
    }

    /**
     * 1.20.1 leaf textures have transparent texels (the newer versions Voxy was written for do not). LOD leaves are baked solid, so the
     * transparent texels turned into dark holes and the whole LOD canopy looked darker and blurrier than the real one.
     * Each hole is filled from the opaque leaf texels around it (a weighted mean over a 5x5 window that wraps around the tile edges, the leaf textures tile) mixed with
     * the face average, a little darker than the leaf itself like the shaded inside of a real canopy. The old fill copied a random opaque texel into every hole
     * (darkened to 70%), which put a salt and pepper pattern of dark pixels over every canopy. The opaque texels are not touched, so the leaf pattern stays crisp.
     */
    private static void fillLeafHoles(ColourDepthTextureData[] textureData) {
        for (var face : textureData) {
            if (face == null) continue;
            int[] c = face.colour();
            int w = face.width(), h = face.height();
            if (w <= 0 || h <= 0 || c.length != w * h) continue;
            long r = 0, g = 0, b = 0, n = 0;
            for (int px : c) {
                if ((px >>> 24) < 128) continue;
                r += px & 0xFF; g += (px >> 8) & 0xFF; b += (px >> 16) & 0xFF; n++;
            }
            if (n == 0) continue;//nothing to take colour from
            if (n == c.length) { darkenLeaf(c); continue; }//no holes
            float avR = (float) r / n, avG = (float) g / n, avB = (float) b / n;
            int[] src = c.clone();//holes are filled from the original opaque texels only, so the result does not depend on the order
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = x + y * w;
                    if ((src[i] >>> 24) >= 128) continue;
                    float wr = 0, wg = 0, wb = 0, ws = 0;
                    for (int dy = -2; dy <= 2; dy++) {
                        for (int dx = -2; dx <= 2; dx++) {
                            if (dx == 0 && dy == 0) continue;
                            int px = src[Math.floorMod(x + dx, w) + Math.floorMod(y + dy, h) * w];
                            if ((px >>> 24) < 128) continue;
                            float wt = 1f / (1f + dx * dx + dy * dy);
                            wr += (px & 0xFF) * wt; wg += ((px >> 8) & 0xFF) * wt; wb += ((px >> 16) & 0xFF) * wt; ws += wt;
                        }
                    }
                    float lr = ws > 0 ? wr / ws : avR, lg = ws > 0 ? wg / ws : avG, lb = ws > 0 ? wb / ws : avB;
                    float mix = ws > 0 ? 0.5f : 0f;
                    int rr = Math.min(255, Math.round((lr * mix + avR * (1f - mix)) * LEAF_HOLE_SHADE));
                    int gg = Math.min(255, Math.round((lg * mix + avG * (1f - mix)) * LEAF_HOLE_SHADE));
                    int bb = Math.min(255, Math.round((lb * mix + avB * (1f - mix)) * LEAF_HOLE_SHADE));
                    c[i] = 0xFF000000 | (bb << 16) | (gg << 8) | rr;
                }
            }
            darkenLeaf(c);
        }
    }

    /** brightness of a filled leaf hole relative to the surrounding leaf texels */
    private static void darkenLeaf(int[] c) {
        if (LEAF_BODY_SHADE == 1.0f) return;//leaf texels stay 1:1 with the real model texture
        for (int i = 0; i < c.length; i++) {
            int px = c[i];
            int rr = Math.round((px & 0xFF) * LEAF_BODY_SHADE), gg = Math.round(((px >> 8) & 0xFF) * LEAF_BODY_SHADE), bb = Math.round(((px >> 16) & 0xFF) * LEAF_BODY_SHADE);
            c[i] = (px & 0xFF000000) | (bb << 16) | (gg << 8) | rr;
        }
    }

    /** brightness of the whole LOD leaf texture: real canopies are much darker than the raw (tinted) leaf texture (1.0 = untouched; Janne wants 1:1 textures) */
    private static final float LEAF_BODY_SHADE = 1.0f;
    private static final float LEAF_HOLE_SHADE = 0.65f;

    /** 1-7 for the four side faces of an opaque sand or snow layer of that many eighths (it fills the bottom of the face, full width), else 0. */
    private static int layerWallCode(BlockState state, int face, ChunkSectionLayer layer) {
        if (face < 2 || layer == ChunkSectionLayer.TRANSLUCENT) return 0;
        if (!(state.is(net.minecraft.world.level.block.Blocks.SNOW) || state.getBlock() instanceof novigen.block.SandLayerBlock)) return 0;
        int layers = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS);
        return layers >= 1 && layers <= 7 ? layers : 0;
    }

    private ModelBakeResultUpload processTextureBakeResult(int blockId, BlockState blockState, ColourDepthTextureData[] textureData, boolean isShaded, boolean darkenedTinting, ChunkSectionLayer layer) {
        if (blockState.is(BlockTags.LEAVES)) {
            fillLeafHoles(textureData);
        }
        if (this.idMappings[blockId] != -1) {
            //This should be impossible to reach as it means that multiple bakes for the same blockId happened and where inflight at the same time!
            throw new IllegalStateException("Block id already added: " + blockId + " for state: " + blockState);
        }

        this.blockStatesInFlightLock.lock();
        if (!this.blockStatesInFlight.contains(blockId)) {
            this.blockStatesInFlightLock.unlock();
            throw new IllegalStateException("processing a texture bake result but the block state was not in flight!!");
        }
        this.blockStatesInFlightLock.unlock();

        //TODO: add thing for `blockState.hasEmissiveLighting()` and `blockState.getLuminance()`

        boolean isFluid = blockState.getBlock() instanceof LiquidBlock;
        int modelId = -1;


        int clientFluidStateId = -1;

        if ((!isFluid) && (!blockState.getFluidState().isEmpty())) {
            //Insert into the fluid LUT
            var fluidState = blockState.getFluidState().createLegacyBlock();

            int fluidStateId = this.mapper.getIdForBlockState(fluidState);

            clientFluidStateId = this.idMappings[fluidStateId];
            if (clientFluidStateId == -1) {
                throw new IllegalStateException("Block has a fluid state but fluid state is not already baked!!!");
            }
        }

        var tintSources = getTintSources(blockState);

        boolean isBiomeColourDependent = false;
        if (tintSources != null) {
            isBiomeColourDependent = isBiomeDependentColour(tintSources, blockState);
        }

        ModelEntry entry;
        {//Deduplicate same entries
            entry = new ModelEntry(textureData, clientFluidStateId, isBiomeColourDependent||tintSources==null?-1:captureColourConstant(tintSources, blockState, DEFAULT_BIOME)|0xFF000000);
            int possibleDuplicate = this.modelTexture2id.getInt(entry);
            if (possibleDuplicate != -1) {//Duplicate found
                this.idMappings[blockId] = possibleDuplicate;
                modelId = possibleDuplicate;
                //Remove from flight
                this.blockStatesInFlightLock.lock();
                if (!this.blockStatesInFlight.remove(blockId)) {
                    this.blockStatesInFlightLock.unlock();
                    throw new IllegalStateException();
                }
                this.blockStatesInFlightLock.unlock();
                return null;
            } else {//Not a duplicate so create a new entry
                modelId = this.modelTexture2id.size();
                //NOTE: we set the mapping at the very end so that race conditions with this and getMetadata dont occur
                //this.idMappings[blockId] = modelId;
                this.modelTexture2id.put(entry, modelId);
            }
        }

        if (isFluid) {
            this.fluidStateLUT[modelId] = modelId;
        } else if (clientFluidStateId != -1) {
            this.fluidStateLUT[modelId] = clientFluidStateId;
        }


        int checkMode = layer==ChunkSectionLayer.SOLID?TextureUtils.WRITE_CHECK_STENCIL:TextureUtils.WRITE_CHECK_ALPHA;




        ModelBakeResultUpload uploadResult = new ModelBakeResultUpload(!this.rasterUV);
        uploadResult.modelId = modelId;
        long uploadPtr = uploadResult.model.address;

        //TODO: implement;
        // TODO: if it has a constant colour instead... idk why (apparently for things like spruce leaves)?? but premultiply the texture data by the constant colour

        //If it contains fluid but isnt a fluid
        if ((!isFluid) && (!blockState.getFluidState().isEmpty()) && clientFluidStateId != -1) {

            //Or it with the fluid state biome dependency
            isBiomeColourDependent |= ModelQueries.isBiomeColoured(this.getModelMetadataFromClientId(clientFluidStateId));
        }



        //TODO: special case stuff like vines and glow lichen, where it can be represented by a single double sided quad
        // since that would help alot with perf of lots of vines, can be done by having one of the faces just not exist and the other be in no occlusion mode

        var depths = computeModelDepth(textureData, checkMode, layer!=ChunkSectionLayer.SOLID?TextureUtils.DEPTH_MODE_MIN:TextureUtils.DEPTH_MODE_AVG);

        //TODO: THIS, note this can be tested for in 2 ways, re render the model with quad culling disabled and see if the result
        // is the same, (if yes then needs double sided quads)
        // another way to test it is if e.g. up and down havent got anything rendered but the sides do (e.g. all plants etc)
        boolean needsDoubleSidedQuads = (depths[0] < -0.1 && depths[1] < -0.1) || (depths[2] < -0.1 && depths[3] < -0.1) || (depths[4] < -0.1 && depths[5] < -0.1);


        boolean cullsSame = false;

        {
            //TODO: Could also move this into the RenderDataFactory and do it on the actual blockstates instead of a guestimation
            boolean allTrue = true;
            boolean allFalse = true;
            //Guestimation test for if the block culls itself
            for (var dir : Direction.values()) {
                if (blockState.skipRendering(blockState, dir)) {
                    allFalse = false;
                } else {
                    allTrue = false;
                }
            }

            if (allFalse == allTrue) {//If only some sides where self culled then abort
                cullsSame = false;
                //if (LOGGED_SELF_CULLING_WARNING.add(blockState))
                //    Logger.info("Warning! blockstate: " + blockState + " only culled against its self some of the time");
            }

            if (allTrue) {
                cullsSame = true;
            }
        }


        //Each face gets 1 byte, with the top 2 bytes being for whatever
        long metadata = 0;
        metadata |= isBiomeColourDependent?1:0;
        metadata |= layer == ChunkSectionLayer.TRANSLUCENT?2:0;
        metadata |= needsDoubleSidedQuads?4:0;
        metadata |= ((!isFluid) && !blockState.getFluidState().isEmpty())?8:0;//Has a fluid state accosiacted with it and is not itself a fluid
        metadata |= isFluid?16:0;//Is a fluid

        metadata |= cullsSame?32:0;

        boolean fullyOpaque = true;
        boolean isFallingFluid = isFluid && blockState.getFluidState().hasProperty(net.minecraft.world.level.material.FlowingFluid.FALLING)
                && blockState.getFluidState().getValue(net.minecraft.world.level.material.FlowingFluid.FALLING);

        //TODO: FIXME faces that have the same "alignment depth" e.g. (sizes[0]+sizes[1])~=1 can be merged into a double faced single quad

        //TODO: add a bunch of control config options for overriding/setting options of metadata for each face of each type
        for (int face = 5; face != -1; face--) {//In reverse order to make indexing into the metadata long easier
            long faceUploadPtr = uploadPtr + 4L * face;//Each face gets 4 bytes worth of data
            metadata <<= 8;
            float offset = depths[face];
            //Fluids: no bottom face (coarse water cells showed translucent slabs at level borders). Side faces are kept for every fluid state, the
            // mesher decides per cell (RenderDataFactory.fluidAbove): only cells with the same fluid above them (waterfalls, oil spouts, stacked
            // source blocks) get side faces, surface cells keep just their top face, so no translucent walls where LOD levels meet.
            if (offset < -0.1 || (isFluid && face == 0)) {//Face is empty, so ignore
                metadata |= 0xFF;//Mark the face as non-existent
                //Set to -1 as safepoint
                MemoryUtil.memPutInt(faceUploadPtr, -1);

                fullyOpaque = false;
                continue;
            }
            var faceSize = TextureUtils.computeBounds(textureData[face], checkMode);
            int writeCount = TextureUtils.getWrittenPixelCount(textureData[face], checkMode);

            boolean faceCoversFullBlock = faceSize[0] == 0 && faceSize[2] == 0 &&
                    faceSize[1] == (MODEL_TEXTURE_SIZE-1) && faceSize[3] == (MODEL_TEXTURE_SIZE-1);

            //TODO: use faceSize and the depths to compute if mesh can be correctly rendered

            metadata |= faceCoversFullBlock?2:0;

            //TODO: add alot of config options for the following
            boolean occludesFace = true;
            occludesFace &= layer != ChunkSectionLayer.TRANSLUCENT;//If its translucent, it doesnt occlude

            //TODO: make this an option, basicly if the face is really close, it occludes otherwise it doesnt
            occludesFace &= offset < 0.1;//If the face is rendered far away from the other face, then it doesnt occlude

            if (occludesFace) {
                occludesFace &= ((float)writeCount)/(MODEL_TEXTURE_SIZE * MODEL_TEXTURE_SIZE) > 0.9;// only occlude if the face covers more than 90% of the face
            }
            metadata |= occludesFace?1:0;
            fullyOpaque &= occludesFace;



            boolean canBeOccluded = true;
            //TODO: make this an option on how far/close
            canBeOccluded &= offset < 0.3;//If the face is rendered far away from the other face, then it cant be occluded

            metadata |= canBeOccluded?4:0;

            //Side faces of bottom-aligned layers (sand/snow layers): bits 4-6 = layer count, so the mesher can drop a wall hidden behind an equal or taller layer
            metadata |= (long) layerWallCode(blockState, face, layer) << 4;

            //Face uses its own lighting if its not flat against the adjacent block & isnt traslucent
            metadata |= (offset > 0.01 || layer == ChunkSectionLayer.TRANSLUCENT)?0b1000:0;



            if (MODEL_TEXTURE_SIZE-1 != 15) {
                //Scale face size from 0->this.modelTextureSize-1 to 0->15
                for (int i = 0; i < 4; i++) {
                    faceSize[i] = Math.round((((float) faceSize[i]) / (MODEL_TEXTURE_SIZE - 1)) * 15);
                }
            }

            int faceModelData = 0;
            faceModelData |= faceSize[0] | (faceSize[1]<<4) | (faceSize[2]<<8) | (faceSize[3]<<12);
            //Change the scale from 0->1 (ends inclusive)
            // this is cursed also warning stuff at 63 (i.e half a pixel from the end will be clamped to the end)
            int enc = Math.round(offset*64);
            faceModelData |= Math.min(enc,62)<<16;
            //Still have 11 bits free

            //Stuff like fences are solid, however they have extra side piece that mean it needs to have discard on
            int area = (faceSize[1]-faceSize[0]+1) * (faceSize[3]-faceSize[2]+1);
            boolean needsAlphaDiscard = ((float)writeCount)/area<0.9;//If the amount of area covered by written pixels is less than a threashold, disable discard as its not needed

            needsAlphaDiscard |= layer != ChunkSectionLayer.SOLID;
            needsAlphaDiscard &= layer != ChunkSectionLayer.TRANSLUCENT;//Translucent doesnt have alpha discard
            faceModelData |= needsAlphaDiscard?1<<22:0;

            faceModelData |= ((!faceCoversFullBlock)&&layer != ChunkSectionLayer.TRANSLUCENT)?1<<23:0;//Alpha discard override, translucency doesnt have alpha discard

            //Bits 24,25 are tint metadata
            if (tintSources!=null) {//We have a tint
                int tintState = TextureUtils.computeFaceTint(textureData[face], checkMode);
                if (tintState == 2) {//Partial tint
                    faceModelData |= 1<<24;
                } else if (tintState == 3) {//Full tint
                    faceModelData |= 2<<24;
                }
            }

            MemoryUtil.memPutInt(faceUploadPtr, faceModelData);
        }

        metadata |= fullyOpaque?(1L<<(48+6)):0;

        boolean canBeCorrectlyRendered = true;//This represents if a model can be correctly (perfectly) represented
        // i.e. no gaps

        //block emission
        metadata |= ((long)getBlockLightEmission(blockState))<<(48+7);
        //local port: bit 59 = flowing (non-source) fluid, the mesher keeps its side faces (RenderDataFactory.fluidAbove)
        metadata |= (isFluid && !blockState.getFluidState().isSource()) ? (1L << 59) : 0L;

        this.metadataCache[modelId] = metadata;

        uploadPtr += 4*6;
        //Have 40 bytes free for remaining model data
        // todo: put in like the render layer type ig? along with colour resolver info
        int modelFlags = 0;
        modelFlags |= tintSources != null?1:0;
        modelFlags |= isBiomeColourDependent?2:0;//Basicly whether to use the next int as a colour or as a base index/id into a colour buffer for biome dependent colours
        modelFlags |= layer == ChunkSectionLayer.TRANSLUCENT?4:0;//Is translucent


        //TODO: THIS
        modelFlags |= isShaded?8:0;//model has AO and shade
        //Noviux: leaf blocks are flagged so that shader pack lighting treats their faces like foliage (up facing normal, see quads.frag): the LOD canopy is plain stepped cubes,
        // lit per face a pack makes bright tops and dark sides (a grid), the real bushy leaves are lit softly by the pack's own foliage handling
        modelFlags |= blockState.is(BlockTags.LEAVES)?16:0;
        //Noviux: leaves and fluids always sample mipmaps in the LOD shader (quad_util.glsl); their bakes do not set the shaded flag that normally switches mipmaps on
        modelFlags |= (blockState.is(BlockTags.LEAVES) || isFluid)?32:0;

        //modelFlags |= blockRenderLayer == RenderLayer.getSolid()?0:1;// should discard alpha
        MemoryUtil.memPutInt(uploadPtr, modelFlags); uploadPtr += 4;


        //Temporary override to always be non biome specific
        if (tintSources == null) {
            MemoryUtil.memPutInt(uploadPtr, -1);//Set the default to nothing so that its faster on the gpu
        } else if (!isBiomeColourDependent) {
            MemoryUtil.memPutInt(uploadPtr, entry.tintingColour);
        } else {
            //Populate the list of biomes for the model state
            int biomeIndex = this.modelsRequiringBiomeColours.size() * this.biomes.size();
            MemoryUtil.memPutInt(uploadPtr, biomeIndex);
            this.modelsRequiringBiomeColours.add(new ModelBlockStatePair(modelId, blockState));
            if (!this.biomes.isEmpty()) {
                uploadResult.biomeUploadIndex = biomeIndex;
                long clrUploadPtr = (uploadResult.biomeUpload = new MemoryBuffer(4L * this.biomes.size())).address;
                for (var biome : this.biomes) {
                    MemoryUtil.memPutInt(clrUploadPtr, captureColourConstant(tintSources, blockState, biome) | 0xFF000000); clrUploadPtr += 4;
                }
            }
        }
        uploadPtr += 4;

        //have 32 bytes of free space after here

        //install the custom mapping id if it exists
        if (this.customBlockStateIdMapping != null && this.customBlockStateIdMapping.containsKey(blockState)) {
            MemoryUtil.memPutInt(uploadPtr, this.customBlockStateIdMapping.getInt(blockState));
        } else {
            MemoryUtil.memPutInt(uploadPtr, 0);
        } uploadPtr += 4;


        //Note: if the layer isSolid then need to fill all the points in the texture where alpha == 0 with the average colour
        // of the surrounding blocks but only within the computed face size bounds

        //TODO callback to inject extra data into the model data

        if (uploadResult.hasMips)
            MipGen.putTextures(darkenedTinting, textureData, uploadResult.texture);

        //glGenerateTextureMipmap(this.textures.id);

        //Set the mapping at the very end
        this.idMappings[blockId] = modelId;

        this.blockStatesInFlightLock.lock();
        if (!this.blockStatesInFlight.remove(blockId)) {
            this.blockStatesInFlightLock.unlock();
            throw new IllegalStateException("processing a texture bake result but the block state was not in flight!!");
        }
        this.blockStatesInFlightLock.unlock();

        return uploadResult;
    }

    private static int getBlockLightEmission(BlockState state) {
        boolean isEmissive = state.emissiveRendering(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (isEmissive) {
            return 15;//full bright
        }
        return Math.max(0, Math.min(15, state.getLightEmission()));
    }

    private static final class BiomeUploadResult implements ResultUploader {
        private final MemoryBuffer biomeColourBuffer;
        private final MemoryBuffer modelBiomeIndexPairs;
        private BiomeUploadResult(int biomes, int models) {
            this.biomeColourBuffer = new MemoryBuffer(biomes*models*4);
            this.modelBiomeIndexPairs = new MemoryBuffer(models*8);
        }

        public void upload(ModelStore store) {
            this.upload(store.modelBuffer, store.modelColourBuffer);
        }

        public void upload(GlBuffer modelBuffer, GlBuffer modelColourBuffer) {
            this.biomeColourBuffer.cpyTo(UploadStream.INSTANCE.upload(modelColourBuffer, 0, this.biomeColourBuffer.size));

            //TODO: optimize this to like a compute scatter update or something
            long ptr = this.modelBiomeIndexPairs.address;
            for (long offset = 0; offset < this.modelBiomeIndexPairs.size; offset += 8) {
                long v = MemoryUtil.memGetLong(ptr);ptr += 8;
                MemoryUtil.memPutInt(UploadStream.INSTANCE.upload(modelBuffer, (MODEL_SIZE*(v&((1L<<32)-1)))+ 4*6 + 4, 4), (int) (v>>>32));
            }

            this.biomeColourBuffer.free();
            this.modelBiomeIndexPairs.free();
        }

        public void free() {
            if (!this.biomeColourBuffer.isFreed()) {
                this.biomeColourBuffer.free();
                this.modelBiomeIndexPairs.free();
            }
        }
    }

    private BiomeUploadResult addBiome0(int id, Biome biome) {
        if (biome == null) {
            throw new IllegalStateException("Null biome");
        }
        for (int i = this.biomes.size(); i <= id; i++) {
            this.biomes.add(null);
        }
        var oldBiome = this.biomes.set(id, biome);

        if (oldBiome != null && oldBiome != biome) {
            throw new IllegalStateException("Biome was put in an id that was not null");
        }
        if (oldBiome == biome) {
            Logger.error("Biome added was a duplicate: " + id);
            return null;
        }

        if (this.modelsRequiringBiomeColours.isEmpty()) return null;

        var result = new BiomeUploadResult(this.biomes.size(), this.modelsRequiringBiomeColours.size());

        int i = 0;
        long modelUpPtr = result.modelBiomeIndexPairs.address;
        for (var entry : this.modelsRequiringBiomeColours) {
            var colourProvider = getTintSources(entry.state);
            if (colourProvider == null) {
                throw new IllegalStateException();
            }
            //Populate the list of biomes for the model state
            int biomeIndex = (i++) * this.biomes.size();
            MemoryUtil.memPutLong(modelUpPtr, Integer.toUnsignedLong(entry.model)|(Integer.toUnsignedLong(biomeIndex)<<32));modelUpPtr+=8;
            long clrUploadPtr = result.biomeColourBuffer.address + biomeIndex * 4L;
            for (var biomeE : this.biomes) {
                if (biomeE == null) {
                    continue;//If null, ignore
                }
                MemoryUtil.memPutInt(clrUploadPtr, captureColourConstant(colourProvider, entry.state, biomeE)|0xFF000000); clrUploadPtr += 4;
            }
        }

        return result;
    }

    /** Probe world used to evaluate block/fluid colour providers outside a real level. */
    private static final class ProbeGetter implements net.minecraft.world.level.BlockAndTintGetter {
        private final BlockState state;
        private final Biome biome;
        private final boolean[] biomeDependent;
        ProbeGetter(BlockState state, Biome biome, boolean[] biomeDependent) {
            this.state = state; this.biome = biome; this.biomeDependent = biomeDependent;
        }
        @Override public float getShade(Direction direction, boolean shade) { return 1.0f; }
        @Override public LevelLightEngine getLightEngine() { throw new UnsupportedOperationException(); }
        @Override public int getBrightness(LightLayer type, BlockPos pos) { return 0; }
        @Override public int getRawBrightness(BlockPos pos, int amount) { return 0; }
        @Override public int getBlockTint(BlockPos pos, ColorResolver colorResolver) {
            if (this.biomeDependent != null) { this.biomeDependent[0] = true; return 0; }
            return colorResolver.getColor(this.biome, 0, 0);
        }
        @Nullable @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) { return this.state; }
        @Override public FluidState getFluidState(BlockPos pos) { return this.state.getFluidState(); }
        @Override public int getHeight() { return 0; }
        @Override public int getMinBuildHeight() { return 0; }
    }

    private static int evalTint(BlockState state, ProbeGetter getter) {
        if (state.getBlock() instanceof LiquidBlock) {
            var fs = state.getFluidState();
            var ext = net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions.of(fs);
            int c = ext.getTintColor(fs, getter, BlockPos.ZERO);
            if (c == 0) {
                //some modded fluids (GTCEu) only implement the world-less getTintColor(): a 0 from the level variant would bake as black
                c = ext.getTintColor();
                if (c == 0) c = -1;
            }
            if (!state.is(net.minecraft.world.level.block.Blocks.WATER) && !state.is(net.minecraft.world.level.block.Blocks.LAVA)) {
                me.cortex.voxy.common.Logger.info("noviux fluid tint: " + state.getBlock() + " -> 0x" + Integer.toHexString(c));
            }
            return c;
        }
        var colors = Minecraft.getInstance().getBlockColors();
        //Models can tint any quad index, not only 0 (Immersive Weathering grassy blocks tint their grass top and side overlay with index 1,
        //its base layer has none). The bake has one colour per model, so take the first index that has a colour provider answer.
        for (int tintIndex = 0; tintIndex < MAX_TINT_INDEX_PROBED; tintIndex++) {
            int c = colors.getColor(state, getter, BlockPos.ZERO, tintIndex);
            if (c != -1) return c;
        }
        return -1;
    }

    private static final int MAX_TINT_INDEX_PROBED = 4;

    /** Returns the state itself as a marker if it has a colour provider, else null. */
    private static BlockState getTintSources(BlockState block) {
        int c = evalTint(block, new ProbeGetter(block, Minecraft.getInstance().level.registryAccess().registryOrThrow(Registries.BIOME).get(Biomes.PLAINS), null));
        if (block.getBlock() instanceof LiquidBlock) {
            return c == 0xFFFFFFFF || c == -1 ? null : block;
        }
        return c == -1 ? null : block;
    }

    private static int captureColourConstant(BlockState tintSources, BlockState state, Biome biome) {
        int c = evalTint(state, new ProbeGetter(state, biome, null));
        return c;
    }

    private static boolean isBiomeDependentColour(BlockState tintSources, BlockState state) {
        boolean[] biomeDependent = new boolean[1];
        evalTint(state, new ProbeGetter(state, null, biomeDependent));
        return biomeDependent[0];
    }

    private static float[] computeModelDepth(ColourDepthTextureData[] textures, int checkMode) {
        return computeModelDepth(textures, checkMode, TextureUtils.DEPTH_MODE_AVG);
    }

    private static float[] computeModelDepth(ColourDepthTextureData[] textures, int checkMode, int computeMode) {
        float[] res = new float[6];
        for (var dir : Direction.values()) {
            var data = textures[dir.get3DDataValue()];
            float fd = TextureUtils.computeDepth(data, computeMode, checkMode);//Compute the min float depth, smaller means closer to the camera, range 0-1
            //int depth = Math.round(fd * MODEL_TEXTURE_SIZE);
            //If fd is -1, it means that there was nothing rendered on that face and it should be discarded
            if (fd < -0.1) {
                res[dir.ordinal()] = -1;
            } else {
                res[dir.ordinal()] = fd;//((float) depth)/MODEL_TEXTURE_SIZE;
            }
        }
        return res;
    }

    public int[] _unsafeRawAccess() {
        return this.idMappings;
    }

    public int getModelId(int blockId) {
        int map = this.idMappings[blockId];
        if (map == -1) {
            throw new IdNotYetComputedException(blockId, true);
        }
        return map;
    }

    public boolean hasModelForBlockId(int blockId) {
        return this.idMappings[blockId] != -1;
    }

    public int getFluidClientStateId(int clientBlockStateId) {
        int map = this.fluidStateLUT[clientBlockStateId];
        if (map == -1) {
            throw new IdNotYetComputedException(clientBlockStateId, false);
        }
        return map;
    }

    public final long getModelMetadataFromClientId(int clientId) {
        return this.metadataCache[clientId];
    }


    public void free() {
        this.bakery2.free();
        MemoryUtil.nmemFree(this.bakeScratchBuffer);
        while (!this.uploadResults.isEmpty()) {
            this.uploadResults.poll().free();
        }
    }

    public int getBakedCount() {
        return this.modelTexture2id.size();
    }

    public int getInflightCount() {
        //TODO replace all of this with an atomic?
        int size = this.blockStatesInFlight.size();
        size += this.uploadResults.size();
        size += this.biomeQueue.size();
        size += this.bakeQueue.size();
        return size;
    }


    private static int computeSizeWithMips(int size) {
        int total = 0;
        for (;size!=0;size>>=1) total += size*size;
        return total;
    }
}
