package novigen.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.BlockPos;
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
import novigen.config.NovigenConfig;
import org.joml.Vector3f;

/**
 * The air of the ice caves, only while the camera is in the {@code novigen:ice_caves} biome: weak light (crystals, sprouts) is teal and turns pale blue near its source, torches
 * stay warm, unlit rock keeps a faint blue, and a teal haze gives the big halls depth. Both fade in and out in about two seconds and have a switch each. Shader packs
 * bring their own light and fog and see none of this.
 */
public final class IceCaveAtmosphere {
    private static final ResourceKey<Biome> ICE_CAVES = ResourceKey.create(Registries.BIOME, new ResourceLocation("novigen", "ice_caves"));
    /** Noviux replaces the same overworld effects for its clouds; it calls {@link NovigenClientApi#adjustLightmap} itself */
    private static final String NOVIUX = "voxy";

    private static final float FADE_PER_TICK = 0.025f;
    private static final float FOG_START = 6f, FOG_END = 84f;
    private static final float[] FOG = {0.145f, 0.270f, 0.345f};

    /**
     * The colour of block light at some levels, before its brightness. The game keeps one number per block and not where the light came from: everything that glows in the ice
     * caves stays at 9 or below, so what is brighter can only be a torch or a lamp and is warm.
     */
    private static final float[] LEVELS = {0f, 4f, 7f, 9f, 10.5f, 12f, 14f, 15f};
    private static final float[][] COLOURS = {{0.20f, 0.70f, 1f}, {0.20f, 0.82f, 1f}, {0.34f, 0.92f, 1f}, {0.70f, 0.97f, 1f}, {0.98f, 0.88f, 0.74f},
            {1f, 0.80f, 0.56f}, {1f, 0.80f, 0.52f}, {1f, 0.86f, 0.62f}};
    private static final float[] AMBIENT = {0.170f, 0.250f, 0.315f};
    /** what is left of white light after it went through ice */
    private static final float[] THROUGH_ICE = {0.50f, 0.86f, 1.05f};
    /** what the lightmap has to hold at each light level before the game's own brightness curve, as (red, green, blue) */
    private static final float[][] RAMP = new float[16][];

    static {
        for (int level = 0; level < 16; level++) {
            int i = 0;
            while (i < LEVELS.length - 2 && level > LEVELS[i + 1]) i++;
            float t = (level - LEVELS[i]) / (LEVELS[i + 1] - LEVELS[i]);
            float brightness = 1f - (float) Math.pow(1f - level / 15f, 2.8);
            RAMP[level] = new float[3];
            for (int c = 0; c < 3; c++) RAMP[level][c] = beforeCurve(Mth.lerp(brightness, AMBIENT[c], Mth.lerp(t, COLOURS[i][c], COLOURS[i + 1][c])));
        }
    }

    /** 0 outside .. 1 inside the ice caves, at the last two ticks */
    private static float before, now;

    private IceCaveAtmosphere() {}

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(IceCaveAtmosphere::onTick);
        MinecraftForge.EVENT_BUS.addListener(IceCaveAtmosphere::onFogColour);
        // last, and also after a mod that cancelled the event to take the terrain fog away
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, IceCaveAtmosphere::onFog);
        FMLJavaModLoadingContext.get().getModEventBus().addListener((RegisterDimensionSpecialEffectsEvent e) -> {
            if (!ModList.get().isLoaded(NOVIUX)) e.register(BuiltinDimensionTypes.OVERWORLD_EFFECTS, new Effects());
        });
    }

    /** The overworld as it is, with the light of the ice caves and of the seas. */
    private static final class Effects extends DimensionSpecialEffects.OverworldEffects {
        @Override
        public void adjustLightmapColors(ClientLevel level, float partialTicks, float skyDarken, float blockLightRedFlicker, float skyLight, int blockLevel, int skyLevel,
                Vector3f colors) {
            NovigenClientApi.adjustLightmap(partialTicks, blockLevel, skyLevel, colors);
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

    /** Recolours one entry of the lightmap. Daylight that falls down a shaft turns blue on its way through the ice; under the open sky it keeps its colour. */
    static void adjustLightmap(float partialTicks, int blockLevel, int skyLevel, Vector3f colors) {
        float amount = Mth.lerp(partialTicks, before, now) * Math.min(1f, (15 - skyLevel) / 4f);
        if (amount <= 0f || !NovigenConfig.iceCaveLight) return;
        float[] c = RAMP[blockLevel];
        float day = Math.min(1f, skyLevel / 5f);
        colors.lerp(new Vector3f(Math.max(c[0], colors.x() * THROUGH_ICE[0] * day), Math.max(c[1], colors.y() * THROUGH_ICE[1] * day),
                Math.max(c[2], colors.z() * THROUGH_ICE[2] * day)), amount);
    }

    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        before = now;
        if (mc.level == null) {
            before = now = 0f;
            return;
        }
        if (mc.isPaused()) return;
        BlockPos eye = mc.gameRenderer.getMainCamera().getBlockPosition();
        now = Mth.approach(now, mc.level.getBiome(eye).is(ICE_CAVES) ? 1f : 0f, FADE_PER_TICK);
    }

    /** How strong the haze is; weaker where daylight falls in. */
    private static float haze(Camera camera, double partialTicks) {
        float inside = Mth.lerp((float) partialTicks, before, now);
        ClientLevel level = Minecraft.getInstance().level;
        if (inside <= 0f || level == null || !NovigenConfig.iceCaveFog || camera.getFluidInCamera() != FogType.NONE) return 0f;
        return inside * (1f - 0.6f * level.getBrightness(LightLayer.SKY, camera.getBlockPosition()) / 15f);
    }

    private static void onFogColour(ViewportEvent.ComputeFogColor event) {
        float haze = haze(event.getCamera(), event.getPartialTick());
        if (haze <= 0f) return;
        event.setRed(Mth.lerp(haze, event.getRed(), FOG[0]));
        event.setGreen(Mth.lerp(haze, event.getGreen(), FOG[1]));
        event.setBlue(Mth.lerp(haze, event.getBlue(), FOG[2]));
    }

    private static void onFog(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN || event.getFarPlaneDistance() < FOG_END) return; // blindness and darkness are closer: they stay
        float haze = haze(event.getCamera(), event.getPartialTick());
        if (haze <= 0f) return;
        // blended as 1/distance: from "endless" the haze then closes in evenly
        event.setNearPlaneDistance(1f / Mth.lerp(haze, 1f / Math.max(event.getNearPlaneDistance(), FOG_START), 1f / FOG_START));
        event.setFarPlaneDistance(1f / Mth.lerp(haze, 1f / event.getFarPlaneDistance(), 1f / FOG_END));
        event.setCanceled(true);
    }
}
