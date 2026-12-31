package com.ashfall.terrain.client;

import java.util.function.BooleanSupplier;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import com.ashfall.terrain.config.TerraConfig;
import org.joml.Vector3f;

/**
 * The air of the ice caves, the vibrant caverns, the sulfur caves and the Ribben caves, only while the camera is in their biome: weak light (crystals, mushrooms, glowworms) takes the colour of the
 * cave, torches stay warm, unlit rock keeps a faint tint, and a haze gives the big halls depth: teal in the ice, thinner and green in the vibrant caverns, yellowish in the sulfur, dark red in the
 * Ribben caves. Both fade in and out in about two seconds
 * and have a switch each. Shader packs bring their own light and fog and see none of this.
 */
public final class CaveAtmosphere {
    /** Noviux replaces the same overworld effects for its clouds; it calls {@link TerraClientApi#adjustLightmap} itself */
    private static final String NOVIUX = "voxy";

    private static final float FADE_PER_TICK = 0.025f;
    private static final float FOG_START = 6f;

    /**
     * The colour of block light at some levels, before its brightness. The game keeps one number per block and not where the light came from: everything that glows in these
     * caves stays at 9 or below, so what is brighter can only be a torch or a lamp and is warm (the last four).
     */
    private static final float[] LEVELS = {0f, 4f, 7f, 9f, 10.5f, 12f, 14f, 15f};
    private static final float[][] WARM = {{0.98f, 0.88f, 0.74f}, {1f, 0.80f, 0.56f}, {1f, 0.80f, 0.52f}, {1f, 0.86f, 0.62f}};

    private static final Air ICE = new Air("ice_caves", () -> TerraConfig.iceCaveLight, () -> TerraConfig.iceCaveFog,
            new float[][] {{0.20f, 0.70f, 1f}, {0.20f, 0.82f, 1f}, {0.34f, 0.92f, 1f}, {0.70f, 0.97f, 1f}}, new float[] {0.170f, 0.250f, 0.315f},
            new float[] {0.50f, 0.86f, 1.05f}, new float[] {0.145f, 0.270f, 0.345f}, 84f);
    private static final Air VIBRANT = new Air("vibrant_caverns", () -> TerraConfig.vibrantCavernLight, () -> TerraConfig.vibrantCavernFog,
            new float[][] {{0.42f, 0.94f, 0.80f}, {0.45f, 0.94f, 0.82f}, {0.60f, 0.97f, 0.87f}, {0.84f, 1f, 0.93f}}, new float[] {0.205f, 0.232f, 0.225f},
            new float[] {1f, 1f, 1f}, new float[] {0.110f, 0.165f, 0.150f}, 132f);
    private static final Air RIBBEN = new Air("ribben_caves", () -> TerraConfig.ribbenCaveLight, () -> TerraConfig.ribbenCaveFog,
            new float[][] {{1f, 0.42f, 0.40f}, {1f, 0.40f, 0.38f}, {1f, 0.50f, 0.46f}, {1f, 0.66f, 0.58f}}, new float[] {0.225f, 0.165f, 0.180f},
            new float[] {1f, 0.90f, 0.90f}, new float[] {0.150f, 0.062f, 0.075f}, 128f);
    /** nearly neutral, so the yellow and red of the rock stay what they are; the blue flames and the crystals only light it a little */
    private static final Air SULFUR = new Air("sulfur_caves", () -> TerraConfig.sulfurCaveLight, () -> TerraConfig.sulfurCaveFog,
            new float[][] {{0.84f, 0.90f, 0.62f}, {0.86f, 0.92f, 0.66f}, {0.92f, 0.95f, 0.76f}, {0.96f, 0.98f, 0.88f}}, new float[] {0.355f, 0.350f, 0.290f},
            new float[] {1f, 1f, 1f}, new float[] {0.250f, 0.258f, 0.135f}, 118f);
    private static final Air[] AIRS = {ICE, VIBRANT, SULFUR, RIBBEN};

    /** The light and haze of one biome, and how far the camera is in it. */
    private static final class Air {
        final ResourceKey<Biome> biome;
        final BooleanSupplier light, fog;
        /** what is left of daylight that comes down there */
        final float[] daylight;
        final float[] haze;
        final float hazeEnd;
        /** what the lightmap has to hold at each light level before the game's own brightness curve, as (red, green, blue) */
        final float[][] ramp = new float[16][3];
        /** 0 outside .. 1 inside, at the last two ticks */
        float before, now;

        Air(String biome, BooleanSupplier light, BooleanSupplier fog, float[][] glow, float[] ambient, float[] daylight, float[] haze, float hazeEnd) {
            this.biome = ResourceKey.create(Registries.BIOME, new ResourceLocation("ashfall_terrain", biome));
            this.light = light;
            this.fog = fog;
            this.daylight = daylight;
            this.haze = haze;
            this.hazeEnd = hazeEnd;
            for (int level = 0; level < 16; level++) {
                int i = 0;
                while (i < LEVELS.length - 2 && level > LEVELS[i + 1]) i++;
                float t = (level - LEVELS[i]) / (LEVELS[i + 1] - LEVELS[i]);
                float brightness = 1f - (float) Math.pow(1f - level / 15f, 2.8);
                float[] from = i < glow.length ? glow[i] : WARM[i - glow.length], to = i + 1 < glow.length ? glow[i + 1] : WARM[i + 1 - glow.length];
                for (int c = 0; c < 3; c++) this.ramp[level][c] = beforeCurve(Mth.lerp(brightness, ambient[c], Mth.lerp(t, from[c], to[c])));
            }
        }

        float inside(float partialTicks) {
            return Mth.lerp(partialTicks, this.before, this.now);
        }
    }

    private CaveAtmosphere() {}

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(CaveAtmosphere::onTick);
        MinecraftForge.EVENT_BUS.addListener(CaveAtmosphere::onFogColour);
        // last, and also after a mod that cancelled the event to take the terrain fog away
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, CaveAtmosphere::onFog);
        FMLJavaModLoadingContext.get().getModEventBus().addListener((RegisterDimensionSpecialEffectsEvent e) -> {
            if (!ModList.get().isLoaded(NOVIUX)) e.register(BuiltinDimensionTypes.OVERWORLD_EFFECTS, new Effects());
        });
    }

    /** The overworld as it is, with the light of these caves and of the seas. */
    private static final class Effects extends DimensionSpecialEffects.OverworldEffects {
        @Override
        public void adjustLightmapColors(ClientLevel level, float partialTicks, float skyDarken, float blockLightRedFlicker, float skyLight, int blockLevel, int skyLevel,
                Vector3f colors) {
            TerraClientApi.adjustLightmap(partialTicks, blockLevel, skyLevel, colors);
        }
    }

    /** The value that the game's brightness curve (at its default setting) and its last lift of the dark turn into {@code shown}. */
    static float beforeCurve(float shown) {
        float wanted = (Math.min(shown, 1f) - 0.03f) / 0.96f, low = 0f, high = 1f;
        for (int i = 0; i < 24; i++) {
            float x = (low + high) * 0.5f, dark = 1f - x;
            if ((x + 1f - dark * dark * dark * dark) * 0.5f < wanted) low = x;
            else high = x;
        }
        return (low + high) * 0.5f;
    }

    /** Recolours one entry of the lightmap. Daylight that falls down a shaft into the ice turns blue on its way; under the open sky it keeps its colour. */
    static void adjustLightmap(float partialTicks, int blockLevel, int skyLevel, Vector3f colors) {
        for (Air air : AIRS) {
            float amount = air.inside(partialTicks) * Math.min(1f, (15 - skyLevel) / 4f);
            if (amount <= 0f || !air.light.getAsBoolean()) continue;
            float[] c = air.ramp[blockLevel];
            float day = Math.min(1f, skyLevel / 5f);
            colors.lerp(new Vector3f(Math.max(c[0], colors.x() * air.daylight[0] * day), Math.max(c[1], colors.y() * air.daylight[1] * day),
                    Math.max(c[2], colors.z() * air.daylight[2] * day)), amount);
        }
    }

    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.isPaused()) {
            for (Air air : AIRS) air.before = air.now;
            return;
        }
        Holder<Biome> here = mc.level == null ? null : mc.level.getBiome(mc.gameRenderer.getMainCamera().getBlockPosition());
        for (Air air : AIRS) {
            air.before = air.now;
            if (here == null) air.before = air.now = 0f;
            else air.now = Mth.approach(air.now, here.is(air.biome) ? 1f : 0f, FADE_PER_TICK);
        }
    }

    /** How strong the haze is; weaker where daylight falls in. */
    private static float haze(Air air, Camera camera, double partialTicks) {
        float inside = air.inside((float) partialTicks);
        ClientLevel level = Minecraft.getInstance().level;
        if (inside <= 0f || level == null || !air.fog.getAsBoolean() || camera.getFluidInCamera() != FogType.NONE) return 0f;
        return inside * (1f - 0.6f * level.getBrightness(LightLayer.SKY, camera.getBlockPosition()) / 15f);
    }

    private static void onFogColour(ViewportEvent.ComputeFogColor event) {
        for (Air air : AIRS) {
            float haze = haze(air, event.getCamera(), event.getPartialTick());
            if (haze <= 0f) continue;
            event.setRed(Mth.lerp(haze, event.getRed(), air.haze[0]));
            event.setGreen(Mth.lerp(haze, event.getGreen(), air.haze[1]));
            event.setBlue(Mth.lerp(haze, event.getBlue(), air.haze[2]));
        }
    }

    private static void onFog(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
        for (Air air : AIRS) {
            if (event.getFarPlaneDistance() < air.hazeEnd) continue; // blindness and darkness are closer: they stay
            float haze = haze(air, event.getCamera(), event.getPartialTick());
            if (haze <= 0f) continue;
            // blended as 1/distance: from "endless" the haze then closes in evenly
            event.setNearPlaneDistance(1f / Mth.lerp(haze, 1f / Math.max(event.getNearPlaneDistance(), FOG_START), 1f / FOG_START));
            event.setFarPlaneDistance(1f / Mth.lerp(haze, 1f / event.getFarPlaneDistance(), 1f / air.hazeEnd));
            event.setCanceled(true);
        }
    }
}
