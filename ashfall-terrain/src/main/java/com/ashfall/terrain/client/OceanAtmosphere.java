package com.ashfall.terrain.client;

import com.ashfall.terrain.util.GameMath;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import com.ashfall.terrain.config.TerraConfig;
import org.joml.Vector3f;

/**
 * The light under the sea, only while the camera is in the water of an ocean. The game takes one level of daylight away per block of water, so everything
 * deeper than fifteen blocks would be black; here daylight fades slowly with the depth of the camera, as it does in a clear sea. The water is a strong, clean blue
 * everywhere, the haze that far cliffs stand in: azure in the warm seas, darker and closer toward the cold ones. Down in the canyons and in sea caves it gets dark enough for a lamp. Fog
 * and lightmap only, so it costs nothing; shader packs bring their own water and see none of it.
 */
public final class OceanAtmosphere {

    /** Colour of the water near the surface and far down, how far one sees in it (blocks) and how far down the daylight reaches. */
    private record Sea(float[] shallow, float[] deep, float view, float reach) {}

    private static final Map<Identifier, Sea> SEAS = new HashMap<>();

    static {
        Sea warm = new Sea(new float[] {0.05f, 0.62f, 0.98f}, new float[] {0.02f, 0.42f, 0.86f}, 118f, 130f);
        Sea lukewarm = new Sea(new float[] {0.04f, 0.56f, 0.98f}, new float[] {0.015f, 0.36f, 0.80f}, 112f, 130f);
        Sea ocean = new Sea(new float[] {0.03f, 0.48f, 0.94f}, new float[] {0.01f, 0.28f, 0.70f}, 104f, 130f);
        Sea cold = new Sea(new float[] {0.01f, 0.36f, 0.82f}, new float[] {0.005f, 0.24f, 0.64f}, 98f, 130f);
        Sea breakaway = new Sea(new float[] {0.03f, 0.40f, 0.84f}, new float[] {0.01f, 0.25f, 0.65f}, 100f, 130f);
        Sea arctic = new Sea(new float[] {0.04f, 0.38f, 0.80f}, new float[] {0.01f, 0.22f, 0.60f}, 130f, 140f);
        // the red that the rivers of the Acidic Plain carry out, and how it thins
        Sea acidic = new Sea(new float[] {0.46f, 0.06f, 0.12f}, new float[] {0.24f, 0.02f, 0.06f}, 44f, 70f);
        Sea shallows = new Sea(new float[] {0.34f, 0.16f, 0.38f}, new float[] {0.18f, 0.08f, 0.26f}, 62f, 90f);
        Sea drift = new Sea(new float[] {0.17f, 0.32f, 0.70f}, new float[] {0.08f, 0.18f, 0.50f}, 84f, 110f);
        put(warm, "minecraft:warm_ocean");
        put(lukewarm, "minecraft:lukewarm_ocean", "minecraft:deep_lukewarm_ocean");
        put(ocean, "minecraft:ocean", "minecraft:deep_ocean", "ashfall_terrain:rocky_ridges", "ashfall_terrain:basalt_coast");
        put(cold, "minecraft:cold_ocean", "minecraft:deep_cold_ocean");
        put(breakaway, "ashfall_terrain:breakaway_ocean");
        put(acidic, "ashfall_terrain:acidic_plain");
        put(shallows, "ashfall_terrain:acidic_shallows_ocean");
        put(drift, "ashfall_terrain:acidic_drift_ocean");
        put(arctic, "ashfall_terrain:arctic_serene", "minecraft:frozen_ocean", "minecraft:deep_frozen_ocean", "ashfall_terrain:the_arctic", "ashfall_terrain:arctic_tundra");
    }

    private static void put(Sea sea, String... biomes) {
        for (String b : biomes) SEAS.put(Identifier.parse(b), sea);
    }

    private static final float FADE_PER_TICK = 0.04f;
    /** 0 in any other water .. 1 in an ocean; the colours and the view drift from sea to sea; how much rock is overhead */
    private static float before, now, cover;
    private static final float[] SHALLOW = new float[3], DEEP = new float[3];
    private static float view = 90f, reach = 84f;
    /** what the lightmap gets while the camera is under water, worked out once a tick */
    private static final float[] LIFT = new float[3];

    private OceanAtmosphere() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(OceanAtmosphere::onTick);
        NeoForge.EVENT_BUS.addListener(OceanAtmosphere::onFogColour);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, OceanAtmosphere::onFog); // last
    }

    /** What drifts in the water: the game's specks are violet, in a sea they are pale flakes of what sinks down from the surface. */
    @SuppressWarnings("unchecked") // the provider stands under its own particle type
    static void onSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> Minecraft.getInstance().particleEngine.resourceManager.providers.computeIfPresent(ParticleTypes.UNDERWATER, (key, provider) -> {
            ParticleProvider<SimpleParticleType> own = (ParticleProvider<SimpleParticleType>) provider;
            return (ParticleProvider<SimpleParticleType>) (type, level, x, y, z, dx, dy, dz, random) -> {
                Particle speck = own.createParticle(type, level, x, y, z, dx, dy, dz, random);
                if (speck instanceof SingleQuadParticle flake && now > 0.5f && TerraConfig.oceanLight) {
                    float pale = 0.62f + 0.3f * level.getRandom().nextFloat();
                    flake.setColor(pale * Mth.lerp(0.75f, 1f, SHALLOW[0]), pale * Mth.lerp(0.35f, 1f, SHALLOW[1]), pale);
                    flake.scale(0.6f);
                    flake.setParticleSpeed(0.0, -0.004, 0.0);
                }
                return speck;
            };
        }));
    }

    private static boolean submerged() {
        return Minecraft.getInstance().gameRenderer.mainCamera().getFogType() == FogType.WATER;
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        before = now;
        ClientLevel level = mc.level;
        if (level == null) {
            before = now = 0f;
            return;
        }
        if (mc.isPaused()) return;
        boolean under = submerged();
        BlockPos eye = mc.gameRenderer.mainCamera().blockPosition();
        Sea sea = TerraConfig.oceanLight && under ? level.getBiome(eye).unwrapKey().map(k -> SEAS.get(k.identifier())).orElse(null) : null;
        if (sea == null) {
            now = under ? Mth.approach(now, 0f, FADE_PER_TICK) : 0f;
        } else {
            boolean first = now == 0f && before == 0f;
            // straight into the sea from the air, gently from a river
            now = first && mc.gameRenderer.mainCamera().entity().tickCount > 0 ? 1f : Mth.approach(now, 1f, FADE_PER_TICK);
            float drift = first ? 1f : 0.03f;
            for (int c = 0; c < 3; c++) {
                SHALLOW[c] = Mth.lerp(drift, SHALLOW[c], sea.shallow[c]);
                DEEP[c] = Mth.lerp(drift, DEEP[c], sea.deep[c]);
            }
            view = Mth.lerp(drift, view, sea.view);
            reach = Mth.lerp(drift, reach, sea.reach);
            cover = Mth.approach(cover, roofed(level, eye) ? 1f : 0f, first ? 1f : 0.05f);
        }
        float light = 0.12f + 0.10f * daylight(level) + 0.78f * (float) Math.exp(-depth(level, eye.getY()) / reach) * daylight(level);
        light *= 1f - 0.62f * cover;
        float most = Math.max(SHALLOW[0], Math.max(SHALLOW[1], SHALLOW[2]));
        for (int c = 0; c < 3; c++) LIFT[c] = most <= 0f ? 0f : light * Mth.lerp(0.26f, 1f, SHALLOW[c] / most);
        TintedLightmap.beforeCurve(LIFT);
        // The dark frame of the screen follows the game's own light level, which is 0 down here: it would sit on a bright picture. The border's red warning stays.
        if (now >= 0.5f && under && TerraConfig.oceanLight) mc.gui.hud.vignetteBrightness = 0f;
    }

    /** Rock right above, as in a sea cave; ice lets the light through. */
    private static boolean roofed(ClientLevel level, BlockPos eye) {
        BlockPos.MutableBlockPos p = eye.mutable();
        for (int i = 0; i < 48; i++) {
            p.move(0, 1, 0);
            BlockState s = level.getBlockState(p);
            if (s.isAir()) return false;
            if (!s.getFluidState().is(FluidTags.WATER)) return !s.is(BlockTags.ICE) && s.isSolidRender();
        }
        return false;
    }

    private static float depth(ClientLevel level, double y) {
        return Math.max(0f, (float) (level.getSeaLevel() - y));
    }

    /** 1 at noon, about 0.2 at night. */
    private static float daylight(ClientLevel level) {
        float factor = Minecraft.getInstance().gameRenderer.mainCamera().attributeProbe().getValue(EnvironmentAttributes.SKY_LIGHT_FACTOR, 1f);
        return GameMath.clamp((factor - 0.05f) / 0.95f, 0.2f, 1f);
    }

    /** Whether the light of the sea is on, if only a little. */
    static boolean lightOn() {
        return now > 0f && TerraConfig.oceanLight && submerged();
    }

    /** Lifts one entry of the lightmap to what daylight there is at this depth. */
    static void adjustLightmap(float partialTicks, int blockLevel, int skyLevel, Vector3f colors) {
        float amount = Mth.lerp(partialTicks, before, now);
        if (amount <= 0f || !TerraConfig.oceanLight || !submerged()) return;
        colors.set(Math.max(colors.x(), LIFT[0] * amount), Math.max(colors.y(), LIFT[1] * amount), Math.max(colors.z(), LIFT[2] * amount));
    }

    /** 0 where this class has nothing to say, up to 1. */
    private static float strength(Camera camera, double partialTicks) {
        if (camera.getFogType() != FogType.WATER || !TerraConfig.oceanLight || Minecraft.getInstance().level == null) return 0f;
        if (camera.entity() instanceof LivingEntity e && (e.hasEffect(MobEffects.BLINDNESS) || e.hasEffect(MobEffects.DARKNESS))) return 0f;
        return Mth.lerp((float) partialTicks, before, now);
    }

    private static void onFogColour(ViewportEvent.ComputeFogColor event) {
        float strength = strength(event.getCamera(), event.getPartialTick());
        if (strength <= 0f) return;
        ClientLevel level = Minecraft.getInstance().level;
        float depth = depth(level, event.getCamera().position().y), down = 1f - (float) Math.exp(-depth / 42f);
        float bright = (0.12f + 0.88f * daylight(level)) * (0.16f + 0.84f * (float) Math.exp(-depth / (2.2f * reach))) * (1f - 0.55f * cover);
        event.setRed(Mth.lerp(strength, event.getRed(), Mth.lerp(down, SHALLOW[0], DEEP[0]) * bright));
        event.setGreen(Mth.lerp(strength, event.getGreen(), Mth.lerp(down, SHALLOW[1], DEEP[1]) * bright));
        event.setBlue(Mth.lerp(strength, event.getBlue(), Mth.lerp(down, SHALLOW[2], DEEP[2]) * bright));
    }

    private static void onFog(ViewportEvent.RenderFog event) {
        float strength = strength(event.getCamera(), event.getPartialTick());
        if (strength <= 0f) return;
        float limit = event.getFogData().renderDistanceEnd;
        // the first seconds under water stay hazy, as in the plain game: its far plane grows to 96 while the eyes adapt
        float adapted = GameMath.clamp(event.getFarPlaneDistance() / Math.min(96f, limit), 0.25f, 1f);
        float far = Math.min(view * adapted, limit);
        event.setNearPlaneDistance(Mth.lerp(strength, event.getNearPlaneDistance(), 0.10f * far));
        event.setFarPlaneDistance(Mth.lerp(strength, event.getFarPlaneDistance(), far));
        event.getFogData().cloudEnd = event.getFarPlaneDistance();
        event.getFogData().skyEnd = Mth.lerp(strength, event.getFogData().skyEnd, 8f); // no black underside of the sky where the ground is not loaded yet
    }
}
