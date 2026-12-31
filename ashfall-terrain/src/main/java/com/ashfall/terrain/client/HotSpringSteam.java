package com.ashfall.terrain.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import com.ashfall.terrain.TerraHotSpringBlocks;
import com.ashfall.terrain.config.TerraConfig;

/** The steam that lies over the water of the hot springs, around the camera and only in their biome. */
final class HotSpringSteam {
    private static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME, new ResourceLocation("ashfall_terrain", "hot_springs"));
    /** places looked at in a tick, and how far from the camera */
    private static final int TRIES = 18, REACH = 44;

    private HotSpringSteam() {}

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(HotSpringSteam::onTick);
    }

    static void onParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(TerraHotSpringBlocks.STEAM.get(), sprites -> (ParticleProvider<SimpleParticleType>) (type, level, x, y, z, dx, dy, dz) ->
                new Puff(level, x, y, z, dx, dy, dz, sprites));
    }

    private static void onTick(TickEvent.ClientTickEvent event) {
        Minecraft game = Minecraft.getInstance();
        ClientLevel level = game.level;
        if (event.phase != TickEvent.Phase.END || level == null || game.isPaused() || !TerraConfig.hotSpringSteam || !level.dimensionType().natural()) return;
        BlockPos camera = game.gameRenderer.getMainCamera().getBlockPosition();
        RandomSource rand = level.random;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < TRIES; i++) {
            int x = camera.getX() + rand.nextInt(2 * REACH + 1) - REACH, z = camera.getZ() + rand.nextInt(2 * REACH + 1) - REACH;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            if (Math.abs(y - camera.getY()) > REACH || !level.getBlockState(p.set(x, y - 1, z)).is(Blocks.WATER) || !level.getBiome(p).is(BIOME)) continue;
            level.addParticle(TerraHotSpringBlocks.STEAM.get(), x + rand.nextDouble(), y + 0.05, z + rand.nextDouble(), (rand.nextDouble() - 0.5) * 0.02, 0.025,
                    (rand.nextDouble() - 0.5) * 0.02);
        }
    }

    /** One puff: grows and thins out on its way up. */
    private static final class Puff extends TextureSheetParticle {
        private final float full;

        Puff(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z);
            this.xd = dx;
            this.yd = dy;
            this.zd = dz;
            this.lifetime = 70 + this.random.nextInt(60);
            this.full = 0.7f + this.random.nextFloat() * 0.8f;
            this.quadSize = this.full * 0.35f;
            this.hasPhysics = false;
            this.friction = 0.985f;
            float shade = 0.95f + 0.05f * this.random.nextFloat();
            setColor(shade, shade, shade);
            this.alpha = 0.0f;
            this.roll = this.oRoll = this.random.nextFloat() * Mth.TWO_PI;
            pickSprite(sprites);
        }

        @Override
        public void tick() {
            super.tick();
            this.oRoll = this.roll;
            float t = this.age / (float) this.lifetime;
            this.quadSize = this.full * (0.35f + 1.15f * t);
            this.alpha = 0.5f * Mth.clamp(t * 6.0f, 0.0f, 1.0f) * (1.0f - t);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }
}
