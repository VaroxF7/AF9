package me.cortex.voxy.client.core.model.bakery;

import com.mojang.blaze3d.vertex.PoseStack;
import me.cortex.voxy.client.core.model.ModelFactory;
import me.cortex.voxy.common.util.UnsafeUtil;
import net.minecraft.client.Minecraft;
import me.cortex.voxy.client.compat.ChunkSectionLayer;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraft.util.RandomSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.ARBDirectStateAccess.glGetTextureImage;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL11C.GL_RGBA;
import static org.lwjgl.opengl.GL12.GL_PACK_IMAGE_HEIGHT;
import static org.lwjgl.opengl.GL15C.glBindBuffer;
import static org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER;
import static org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER;
import static org.lwjgl.opengl.GL30C.glBindFramebuffer;

public class SoftwareModelTextureBakery {
    //Note: the first bit of metadata is if alpha discard is enabled
    private static final Matrix4f[] VIEWS = new Matrix4f[6];

    private final ReuseVertexConsumer opaqueVC = new ReuseVertexConsumer();
    private final ReuseVertexConsumer translucentVC = new ReuseVertexConsumer(1/*has discard*/);
    private final SoftwareRasterizer rasterizer = new SoftwareRasterizer(ModelFactory.MODEL_TEXTURE_SIZE);

    public SoftwareModelTextureBakery() {
    }

    public void setupTexture() {
        int texId = Minecraft.getInstance().getTextureManager().getTexture(new ResourceLocation("minecraft", "textures/atlas/blocks.png")).getId();

        int targetMipLevel = 0;

        int width = org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri(texId, targetMipLevel, org.lwjgl.opengl.GL11C.GL_TEXTURE_WIDTH);
        int height = org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri(texId, targetMipLevel, org.lwjgl.opengl.GL11C.GL_TEXTURE_HEIGHT);

        //Just do it ourselves as doing it with b3d has some issues, (doing it ourselves is also just much much much shorter)
        var texture = new int[width * height];

        glFlush();
        glFinish();
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
        glPixelStorei(GL_PACK_ROW_LENGTH, width);
        glPixelStorei(GL_PACK_IMAGE_HEIGHT, 0);
        glPixelStorei(GL_PACK_SKIP_ROWS, 0);
        glPixelStorei(GL_PACK_SKIP_PIXELS, 0);
        glPixelStorei(GL_PACK_ALIGNMENT, 4);
        glGetTextureImage(texId, 0, GL_RGBA, GL_UNSIGNED_BYTE, texture);
        //restore the pixel pack state, vanilla (screenshots, glReadPixels users) expects the defaults
        glPixelStorei(GL_PACK_ROW_LENGTH, 0);
        glPixelStorei(GL_PACK_IMAGE_HEIGHT, 0);
        glPixelStorei(GL_PACK_SKIP_ROWS, 0);
        glPixelStorei(GL_PACK_SKIP_PIXELS, 0);
        glPixelStorei(GL_PACK_ALIGNMENT, 4);
        this.rasterizer.setSamplerTexture(texture, width, height);
    }

    private static final Direction[] BAKE_DIRECTIONS = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null};

    /** bakes the model of the state from every render type it uses (Forge multi layer models: solid base + cutout/translucent overlays), returns the number of quads */
    private int bakeBlockModel(BlockState state) {
        if (state.getRenderShape() == RenderShape.INVISIBLE) {
            return 0;//Dont bake if invisible
        }
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        var rand = RandomSource.create(42L);
        List<RenderType> types;
        try {
            var set = model.getRenderTypes(state, rand, ModelData.EMPTY);
            types = set.isEmpty() ? List.of(ItemBlockRenderTypes.getChunkRenderType(state)) : set.asList();
        } catch (Throwable t) {
            types = List.of(ItemBlockRenderTypes.getChunkRenderType(state));
        }
        int quadCount = 0;
        for (RenderType rt : types) {
            ChunkSectionLayer layer = rt == RenderType.translucent() ? ChunkSectionLayer.TRANSLUCENT : (rt == RenderType.solid() ? ChunkSectionLayer.SOLID : ChunkSectionLayer.CUTOUT);
            var vc = layer == ChunkSectionLayer.TRANSLUCENT ? this.translucentVC : this.opaqueVC;
            for (Direction direction : BAKE_DIRECTIONS) {
                var quads = model.getQuads(state, direction, rand, ModelData.EMPTY, rt);
                quadCount += quads.size();
                for (var quad : quads) {
                    vc.quad(quad, layer, state.is(BlockTags.LEAVES));
                }
            }
        }
        return quadCount;
    }

    /** stand-in for models that cannot be baked without world data: a full cube with the particle sprite of the model on every face, returns the number of quads (0 = no usable sprite) */
    private int bakeStandIn(BlockState state) {
        try {
            var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            var sprite = model.getParticleIcon(ModelData.EMPTY);
            if (sprite == null) return 0;
            var bakery = new net.minecraft.client.renderer.block.model.FaceBakery();
            var from = new Vector3f(0, 0, 0);
            var to = new Vector3f(16, 16, 16);
            int n = 0;
            for (Direction dir : Direction.values()) {
                var face = new net.minecraft.client.renderer.block.model.BlockElementFace(null, -1, "#particle", new net.minecraft.client.renderer.block.model.BlockFaceUV(new float[]{0, 0, 16, 16}, 0));
                var quad = bakery.bakeQuad(from, to, face, sprite, dir, net.minecraft.client.resources.model.BlockModelRotation.X0_Y0, null, true, new ResourceLocation("noviux", "standin"));
                this.opaqueVC.quad(quad, ChunkSectionLayer.SOLID, false);
                n++;
            }
            return n;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** thin centred vertical pillar (width px pixels) using the textures of the state's own model; falls back to the full model if no quads/sprites are found */
    private int bakePillar(BlockState state, int px) {
        try {
            var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            var rand = RandomSource.create(42L);
            var bakery = new net.minecraft.client.renderer.block.model.FaceBakery();
            float lo = 8 - px / 2f, hi = 8 + px / 2f;
            var from = new Vector3f(lo, 0, lo);
            var to = new Vector3f(hi, 16, hi);
            int n = 0;
            for (Direction dir : Direction.values()) {
                var quads = model.getQuads(state, dir, rand, ModelData.EMPTY, null);
                if (quads.isEmpty()) quads = model.getQuads(state, null, rand, ModelData.EMPTY, null).stream().filter(q -> q.getDirection() == dir).toList();
                if (quads.isEmpty()) continue;
                var sprite = quads.get(0).getSprite();
                float[] uv = dir.getAxis() == Direction.Axis.Y ? new float[]{lo, lo, hi, hi} : new float[]{lo, 0, hi, 16};
                var face = new net.minecraft.client.renderer.block.model.BlockElementFace(null, -1, "#pillar", new net.minecraft.client.renderer.block.model.BlockFaceUV(uv, 0));
                var quad = bakery.bakeQuad(from, to, face, sprite, dir, net.minecraft.client.resources.model.BlockModelRotation.X0_Y0, null, true, new ResourceLocation("noviux", "pillar"));
                this.opaqueVC.quad(quad, ChunkSectionLayer.SOLID, false);
                n++;
            }
            if (n == 0) return this.bakeBlockModel(state);
            return n;
        } catch (Throwable t) {
            return this.bakeBlockModel(state);
        }
    }

    /** fraction of the pixels of the six baked faces that are drawn (alpha != 0) */
    private static float coverage(long outputBuffer) {
        int px = ModelFactory.MODEL_TEXTURE_SIZE * ModelFactory.MODEL_TEXTURE_SIZE;
        long drawn = 0;
        for (int i = 0; i < 6; i++) {
            long base = outputBuffer + SINGLE_FACE_OUTPUT_SIZE * i;
            for (int p = 0; p < px; p++) {
                if ((MemoryUtil.memGetInt(base + p * 8L) >>> 24) != 0) drawn++;
            }
        }
        return drawn / (float) (px * 6);
    }

    private void bakeFluidState(BlockState state, int face) {
        var fluid = state.getFluidState();
        boolean translucent = ItemBlockRenderTypes.getRenderLayer(fluid) == RenderType.translucent();
        var vc = translucent ? this.translucentVC : this.opaqueVC;
        if (!translucent) {
            this.opaqueVC.setDefaultMeta(this.opaqueVC.getDefaultMeta()&~1);
        }
        Minecraft.getInstance().getBlockRenderer().renderLiquid(BlockPos.ZERO, new BlockAndTintGetter() {
            @Override
            public float getShade(Direction direction, boolean shade) {
                return 1.0f;
            }

            @Override
            public LevelLightEngine getLightEngine() {
                throw new UnsupportedOperationException();
            }

            @Override
            public int getBrightness(LightLayer type, BlockPos pos) {
                return 0;
            }

            @Override
            public int getRawBrightness(BlockPos pos, int amount) {
                return 0;
            }

            @Override
            public int getBlockTint(BlockPos pos, ColorResolver colorResolver) {
                //This is such a stupid and bad hack, we can inject tinting state here since this is called
                // before the quad is added
                translucentVC.setDefaultMeta(translucentVC.getDefaultMeta()|4);//Tinting
                opaqueVC.setDefaultMeta(opaqueVC.getDefaultMeta()|4);//Tinting
                return -1;
            }

            @Nullable
            @Override
            public BlockEntity getBlockEntity(BlockPos pos) {
                return null;
            }

            @Override
            public BlockState getBlockState(BlockPos pos) {
                if (shouldReturnAirForFluid(pos, face)) {
                    return Blocks.AIR.defaultBlockState();
                }
                return state;
            }

            @Override
            public FluidState getFluidState(BlockPos pos) {
                if (shouldReturnAirForFluid(pos, face)) {
                    return Blocks.AIR.defaultBlockState().getFluidState();
                }

                return state.getFluidState();
            }

            @Override
            public int getHeight() {
                return 0;
            }

            @Override
            public int getMinBuildHeight() {
                return 0;
            }
        }, vc, state, fluid);
        this.translucentVC.setDefaultMeta(0);//Reset default meta
        this.opaqueVC.setDefaultMeta(0);//Reset default meta
    }

    private static boolean shouldReturnAirForFluid(BlockPos pos, int face) {
        var fv = Direction.from3DDataValue(face).getNormal();
        int dot = fv.getX()*pos.getX() + fv.getY()*pos.getY() + fv.getZ()*pos.getZ();
        return dot >= 1;
    }

    public void free() {
        this.opaqueVC.free();
        this.translucentVC.free();
    }

    private static final long SINGLE_FACE_OUTPUT_SIZE = (ModelFactory.MODEL_TEXTURE_SIZE * ModelFactory.MODEL_TEXTURE_SIZE)*8;
    //The outputBuffer layout is different from the non software rasterized ModelTextureBakery
    // in this version the values are simply appended (0,0),(1,0),(2,0),(0,1),(1,1),(2,1)

    public int renderToOutput(BlockState state, long outputBuffer) {
        return renderToOutput(state, outputBuffer, false);
    }

    public int renderToOutput(BlockState state, long outputBuffer, boolean rasterAsUV) {
        return renderToOutput(state, outputBuffer, rasterAsUV, 0);
    }

    /** pillarPx > 0: bake the (log) model as a thin centred vertical pillar that many pixels wide (Dynamic Trees branches) */
    public int renderToOutput(BlockState state, long outputBuffer, boolean rasterAsUV, int pillarPx) {
        MemoryUtil.memSet(outputBuffer,0,16*16*8*6);


        boolean isBlock = true;
        if (state.getBlock() instanceof LiquidBlock) {
            isBlock = false;
        }

        //TODO: support block model entities
        //BakedBlockEntityModel bbem = null;
        if (state.hasBlockEntity()) {
            //bbem = BakedBlockEntityModel.bake(state);
        }

        boolean isAnyShaded = false;
        boolean isAnyDarkend = false;
        boolean anyTranslucent = false;
        boolean anyDiscard = false;
        if (isBlock) {
            boolean standIn = me.cortex.voxy.forge.ModCompat.forcedFullCube(state);
            for (int attempt = 0; attempt < 2; attempt++) {
                isAnyShaded = false;
                isAnyDarkend = false;
                anyTranslucent = false;
                anyDiscard = false;
                this.opaqueVC.reset();
                this.translucentVC.reset();
                int quads = pillarPx > 0 ? this.bakePillar(state, pillarPx) : standIn ? this.bakeStandIn(state) : this.bakeBlockModel(state);
                isAnyShaded |= this.opaqueVC.anyShaded|this.translucentVC.anyShaded;
                isAnyDarkend |= this.opaqueVC.anyDarkendTex|this.translucentVC.anyDarkendTex;
                anyTranslucent |= !this.translucentVC.isEmpty();
                anyDiscard |= this.opaqueVC.anyDiscard;
                if (!(this.opaqueVC.isEmpty()&&this.translucentVC.isEmpty())) {//only render if there... is shit to render
                    for (int i = 0; i < VIEWS.length; i++) {
                        this.rasterizer.setFaceCull(i==1||i==2||i==4);
                        this.rasterizer.clear();
                        this.rasterizer.setUVRaster(rasterAsUV);
                        this.rasterizer.setBlending(false);
                        this.rasterizer.raster(VIEWS[i], this.opaqueVC);
                        this.rasterizer.setBlending(!rasterAsUV);
                        this.rasterizer.raster(VIEWS[i], this.translucentVC);
                        UnsafeUtil.memcpy(this.rasterizer.getRawFramebuffer(), outputBuffer+(SINGLE_FACE_OUTPUT_SIZE*i));
                    }
                } else {
                    MemoryUtil.memSet(outputBuffer, 0, SINGLE_FACE_OUTPUT_SIZE * 6);
                }
                if (pillarPx > 0 || standIn || attempt == 1 || !me.cortex.voxy.forge.ModCompat.autoFallbackEnabled() || state.isAir()) break;
                //models that need world data (connected models, machines drawn by a block entity renderer ...) come out empty or nearly empty: stand in with a cube
                float cov = coverage(outputBuffer);
                if (quads == 0 || cov < me.cortex.voxy.forge.ModCompat.minCoverage()) {
                    if (me.cortex.voxy.forge.ModCompat.nearlyFullShape(state)) {
                        me.cortex.voxy.forge.ModCompat.reportAutoCube(state, quads, cov);
                        standIn = true;
                        continue;
                    }
                    if (quads == 0 && state.getRenderShape() != RenderShape.INVISIBLE) me.cortex.voxy.forge.ModCompat.reportEmptyModel(state);
                }
                break;
            }
        } else {//Is fluid, slow path :(

            if (!(state.getBlock() instanceof LiquidBlock)) throw new IllegalStateException();
            for (int i = 0; i < VIEWS.length; i++) {
                this.opaqueVC.reset();
                this.translucentVC.reset();
                this.bakeFluidState(state, i);
                if (this.opaqueVC.isEmpty()&&this.translucentVC.isEmpty()) continue;
                isAnyShaded |= this.opaqueVC.anyShaded|this.translucentVC.anyShaded;
                isAnyDarkend |= this.opaqueVC.anyDarkendTex|this.translucentVC.anyDarkendTex;
                anyTranslucent |= !this.translucentVC.isEmpty();
                anyDiscard |= this.opaqueVC.anyDiscard;

                this.rasterizer.setFaceCull(i==1||i==2||i==4);

                //The projection matrix
                this.rasterizer.clear();
                this.rasterizer.setUVRaster(rasterAsUV);
                this.rasterizer.setBlending(false);
                this.rasterizer.raster(VIEWS[i], this.opaqueVC);
                this.rasterizer.setBlending(!rasterAsUV);
                this.rasterizer.raster(VIEWS[i], this.translucentVC);
                UnsafeUtil.memcpy(this.rasterizer.getRawFramebuffer(), outputBuffer+(SINGLE_FACE_OUTPUT_SIZE*i));
            }
        }

        return (isAnyShaded?1:0)|(isAnyDarkend?2:0)|(anyTranslucent?4:0)|(anyDiscard?8:0);
    }




    static {
        //the face/direction is the face (e.g. down is the down face)
        addView(0, -90,0, 0, 0);//Direction.DOWN
        addView(1, 90,0, 0, 0b100);//Direction.UP

        addView(2, 0,180, 0, 0b001);//Direction.NORTH
        addView(3, 0,0, 0, 0);//Direction.SOUTH

        addView(4, 0,90, 270, 0b100);//Direction.WEST
        addView(5, 0,270, 270, 0);//Direction.EAST
    }

    private static void addView(int i, float pitch, float yaw, float rotation, int flip) {
        var stack = new PoseStack();
        stack.translate(0.5f,0.5f,0.5f);
        stack.mulPose((makeQuatFromAxisExact(new Vector3f(0,0,1), rotation)));
        stack.mulPose(makeQuatFromAxisExact(new Vector3f(1,0,0), pitch));
        stack.mulPose(makeQuatFromAxisExact(new Vector3f(0,1,0), yaw));
        stack.last().pose().mul(new Matrix4f().scale(1-2*(flip&1), 1-(flip&2), 1-((flip>>1)&2)));
        stack.translate(-0.5f,-0.5f,-0.5f);
        var mat = new Matrix4f(stack.last().pose());

        mat = new Matrix4f().set(
                        2,0,0,0,
                        0,2,0,0,
                        0,0,-2,0,
                        -1,-1,1,1)
                .mul(mat);
        VIEWS[i] = mat;
    }

    private static Quaternionf makeQuatFromAxisExact(Vector3f vec, float angle) {
        angle = (float) Math.toRadians(angle);
        float hangle = angle / 2.0f;
        float sinAngle = (float) Math.sin(hangle);
        float invVLength = (float) (1/Math.sqrt(vec.lengthSquared()));
        return new Quaternionf(vec.x * invVLength * sinAngle,
                vec.y * invVLength * sinAngle,
                vec.z * invVLength * sinAngle,
                Math.cos(hangle));
    }
}
