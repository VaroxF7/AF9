package com.ashfall.terrain.client;

import com.ashfall.terrain.util.GameMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.RegisterEvent;

import com.ashfall.terrain.TerraHotSpringBlocks;
import com.ashfall.terrain.config.TerraConfig;

/** The steam that lies over the water of the hot springs, around the camera and only in their biome. */
final class HotSpringSteam {
    private static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "hot_springs"));
    /** places looked at in a tick, and how far from the camera */
    private static final int TRIES = 18, REACH = 44;

    private HotSpringSteam() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(HotSpringSteam::onTick);
    }

    static void onRegister(RegisterEvent event) {
        event.register(ClientRegistries.PARTICLE_PROVIDER, TerraHotSpringBlocks.STEAM.getId(), () -> ParticleResources.instantiateSpriteParticleRegistration(
                TerraHotSpringBlocks.STEAM.get(), sprites -> (type, level, x, y, z, dx, dy, dz, random) -> new Puff(level, x, y, z, dx, dy, dz, sprites)));
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        ClientLevel level = game.level;
        if (level == null || game.isPaused() || !TerraConfig.hotSpringSteam || level.dimension() != Level.OVERWORLD) return;
        BlockPos camera = game.gameRenderer.mainCamera().blockPosition();
        RandomSource rand = level.getRandom();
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
    private static final class Puff extends SingleQuadParticle {
        private final float full;

        Puff(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z, sprites.first());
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
            setSprite(sprites.get(this.random));
        }

        @Override
        public void tick() {
            super.tick();
            this.oRoll = this.roll;
            float t = this.age / (float) this.lifetime;
            this.quadSize = this.full * (0.35f + 1.15f * t);
            this.alpha = 0.5f * GameMath.clamp(t * 6.0f, 0.0f, 1.0f) * (1.0f - t);
        }

        @Override
        public Layer getLayer() {
            return Layer.TRANSLUCENT;
        }
    }
}
