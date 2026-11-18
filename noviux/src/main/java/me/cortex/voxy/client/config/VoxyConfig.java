package me.cortex.voxy.client.config;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import me.cortex.voxy.client.core.NormalRenderPipeline;
import me.cortex.voxy.client.core.SSAO;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.util.cpu.CpuLayout;
import me.cortex.voxy.commonImpl.VoxyCommon;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.FileReader;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public class VoxyConfig {
    private static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .setPrettyPrinting()
            .excludeFieldsWithModifiers(Modifier.PRIVATE)
            .create();

    public static VoxyConfig CONFIG = loadOrCreate();

    public boolean enabled = true;
    public boolean enableRendering = true;
    public boolean ingestEnabled = true;
    public float sectionRenderDistance = 16;
    public int serviceThreads = (int) Math.max(CpuLayout.getCoreCount()/1.5, 1);
    /** Voxy's own setting, 1:1: a node is split while it covers more than subDivisionSize^2 screen pixels (smaller = finer, Voxy default 64, UI range 28..256) */
    public float subDivisionSize = 64;
    /** Voxy 0.2.6: keep vanilla's own render distance fog (off: vanilla terrain fog is pushed out so it does not hide the LODs) */
    public boolean renderVanillaFog = false;
    /** Voxy 0.2.6 "environmental fog": the LODs get vanilla's atmospheric fog (start -8, end half the view distance, fog colour) */
    public boolean useEnvironmentalFog = false;
    /** LOD quality 0-100 chosen by the user. With dynamic quality on this is the best quality allowed, it is only lowered when the frame rate is low */
    public int qualityPercent = 63;
    /** 2 = quality percent is a log scale of the Voxy subDivisionSize (100% = 28, 63% = 64 = the Voxy default, 0% = 256) */
    public int configVersion = 0;
    /** runtime value used by the traversal (screen space size threshold in pixels, smaller is finer) */
    public transient float effectiveSubDivisionSize = 28;
    /** Noviux: far terrain gets coarser with distance. A node may be (1 + value*distance/1024 blocks) times larger on screen before it is split. 0 = upstream Voxy behaviour */
    public float distanceCoarsening = 0.0f;

    public float baseSubDivisionSize() {
        return Math.max(1f, this.subDivisionSize);
    }

    /** Voxy's slider (0..100, log scale between 28 and 256), shown as the rounded sub division size */
    private static final double SUBDIV_CONST = Math.log(256.0 / 28.0) / Math.log(2.0);
    public static float sliderToSubDiv(int in) {
        return (float) (28.0 * Math.pow(2.0, SUBDIV_CONST * (in / 100.0)));
    }
    public static int subDivToSlider(float in) {
        return Math.max(0, Math.min(100, (int) (Math.log(in / 28.0) / Math.log(2.0) / SUBDIV_CONST * 100.0)));
    }
    /** Voxy has an fps based auto balance for subDivisionSize (disabled in the shipped Fabric build); enabled by default in this port */
    /** 0 off, 1 plain fade */
    public int fadeStyle = 1;
    /** width of the fade band as a fraction of the far edge */
    public float fadeBand = 0.2f;
    /** Noviux: skip faces deep inside leaf canopies in the vanilla chunk meshes */
    public boolean cullLeaves = true;
    /** HUD line with the SeedGen progress while it generates chunks (like Distant Horizons' generation indicator) */
    public boolean seedgenIndicator = true;
    /** Noviux clouds: draw clouds out to the LOD distance, sorted against LOD terrain (no shader pack) */
    public boolean cloudsOverLods = true;
    /** Noviux cloud mode: 0 vanilla clouds (out to the LOD distance), 1 Better Clouds, 2 off. Replaces Embeddium's clouds option. */
    public int cloudMode = 0;
    public int betterCloudsOpacityPercent = 100;
    public int betterCloudsBrightnessPercent = 100;
    /** Noviux: cross-fade vanilla terrain into LOD at the edge of the vanilla render distance (no shader pack) */
    public boolean seamFade = true;
    public int seamFadeChunks = 4;
    /** Noviux saturation of the normal game (no shader pack), 100 = unchanged */
    public int saturationPercent = 110;
    /** experimental: draw LODs (flat, unlit) into the shader pack gbuffer albedo while a pack is active */
    public boolean shaderLodExperimental = true;
    /** experimental: write LODs into the shader pack G-buffer (pack lights them, but its fog currently washes them out). Off = LODs composited after the pack with plain colour */
    public boolean shaderLodGbuffer = true;
    /** use the port of Voxy's own Iris integration when the shader pack provides a voxy patch (falls back to the composite mode otherwise) */
    public boolean shaderLodIris = true;
    /** local port: anti-aliasing of the LOD image when no shader pack is active (blit post pass) */
    public boolean lodAntiAliasing = true;
    /** local port: video memory for LODs in MB (geometry buffer + texture atlas + LOD buffers), 0 = Auto from the detected VRAM (see VramBudget) */
    public int vramLodBudgetMb = 0;
    /** local port: video memory always kept free for the shader pack and the game in MB, 0 = Auto (see VramBudget) */
    public int vramShaderReserveMb = 0;
    /** -Dnoviux.forcegen=iris|gbuffer|composite (debug/autotest): choose the shader pack path without touching the saved config */
    private static final String FORCE_GEN = System.getProperty("noviux.forcegen", "");

    public boolean useShaderIris() {
        return FORCE_GEN.isEmpty() ? this.shaderLodIris : FORCE_GEN.equals("iris");
    }

    public boolean useShaderGbuffer() {
        return FORCE_GEN.isEmpty() ? this.shaderLodGbuffer : FORCE_GEN.equals("gbuffer");
    }

    public boolean dynamicQuality = false;
    public int dynamicQualityMinFps = 60;
    public int dynamicQualityMaxFps = 90;
    /** far chunk generation (FarFeeder) */
    public boolean farGeneration = false;
    public int farGenerationPerTick = 2;
    /** milliseconds per server tick the feeder may spend ingesting chunks on the server thread (gameplay always comes first) */
    public int farGenerationBudgetMs = 2;
    public int farGenerationRadiusChunks = 96;
    /** LOD water tuning to match vanilla water at the border (1.0 = unchanged) */
    public float lodWaterBrightness = 1.0f;
    public float lodWaterOpacity = 1.0f;
    public String fogMode;
    public boolean dontUseSodiumBuilderThreads = false;
    public String ssaoMode;

    public SSAO.SSAOMode getSSAOMode() {
        var DEFAULT = SSAO.SSAOMode.AUTO;
        if (this.ssaoMode == null) return DEFAULT;
        try {
            return SSAO.SSAOMode.valueOf(this.ssaoMode.toUpperCase(Locale.ROOT));
        } catch (Exception e) { return DEFAULT; }
    }

    public void setSSAOMode(SSAO.SSAOMode mode) {
        this.ssaoMode = mode.name().toLowerCase(Locale.ROOT);
    }


    /** Voxy 0.2.6 fog, 1:1: the LODs only get fog when "environmental fog" is on; the vanilla terrain fog is pushed out unless "render vanilla fog" is on. The world edge fade is Noviux's own (fadeStyle). */
    public NormalRenderPipeline.FogMode getFogMode() {
        return this.useEnvironmentalFog ? NormalRenderPipeline.FogMode.FOG_AND_FADE : NormalRenderPipeline.FogMode.FADE;
    }

    public void setFogMode(NormalRenderPipeline.FogMode mode) {
    }


    private static VoxyConfig loadOrCreate() {
        if (VoxyCommon.isAvailable()) {
            var path = getConfigPath();
            if (Files.exists(path)) {
                try (FileReader reader = new FileReader(path.toFile())) {
                    var conf = GSON.fromJson(reader, VoxyConfig.class);
                    if (conf != null) {
                        //the master switch is not exposed in the Noviux page, a saved false (written while voxy was briefly unavailable at startup) must never leave the LODs off
                        conf.enabled = true;
                        if (conf.configVersion < 3) {//3: the shader pack fallback for packs without a voxy.json is the G-buffer path (LOD drawn into the pack's own terrain targets)
                            conf.shaderLodGbuffer = true;
                        }
                        if (conf.configVersion < 4) {//4: cheaper defaults (AUTO ssao = basic, distance coarsening on, quality 63)
                            conf.ssaoMode = null;
                            conf.distanceCoarsening = 1.0f;
                            conf.qualityPercent = Math.min(conf.qualityPercent, 63);
                            Logger.info("voxy config migrated: SSAO auto, distance coarsening on, LOD quality capped at 63");
                        }
                        if (conf.configVersion < 2) {//older files stored a linear scale whose default (100) meant the finest detail possible (about 5x the triangles of Voxy's default)
                            conf.qualityPercent = 63;
                            conf.dynamicQuality = false;
                            Logger.info("voxy config migrated: LOD quality reset to the Voxy default (sub division size 64)");
                        }
                        //LOD render distance range of the Noviux page: 64 to 512 chunks (2 to 16 top level LOD units)
                        if (conf.sectionRenderDistance < 2f || conf.sectionRenderDistance > 16f) {
                            float clamped = Math.max(2f, Math.min(16f, conf.sectionRenderDistance));
                            Logger.info("voxy config: LOD render distance " + (conf.sectionRenderDistance * 32) + " chunks is outside 64-512, set to " + (clamped * 32));
                            conf.sectionRenderDistance = clamped;
                        }
                        if (conf.configVersion < 5) {//5: far chunk generation is now the optional pregenerator (Noviux page), off by default
                            conf.farGeneration = false;
                        }
                        if (conf.configVersion < 6) {//6: Voxy's own "pixels^2 of subdivision size" replaces the quality percent (100% = 28 ... 0% = 256, same curve)
                            conf.subDivisionSize = (float) (256.0 * Math.pow(28.0 / 256.0, Math.max(0, Math.min(100, conf.qualityPercent)) / 100.0));
                            Logger.info("voxy config migrated: sub division size " + conf.subDivisionSize + " from quality " + conf.qualityPercent + "%");
                        }
                        conf.farGeneration = false; conf.configVersion = 6;
                        conf.save();
                        return conf;
                    } else {
                        Logger.error("Failed to load voxy config, resetting");
                    }
                } catch (IOException e) {
                    Logger.error("Could not load config", e);
                } catch (JsonParseException e) {
                    Logger.error("Could not parse config", e);
                }
                Logger.info("Error during config loading, creating new");
            } else {
                Logger.info("Config file doesnt exist, creating new");
            }
            var config = new VoxyConfig();
            config.configVersion = 6;
            config.save();
            return config;
        } else {
            var config = new VoxyConfig();
            config.enabled = false;
            config.enableRendering = false;
            return config;
        }
    }

    public void save() {
        if (!VoxyCommon.isAvailable()) {
            Logger.info("Not saving config since voxy is unavalible");
            return;
        }

        try {
            Files.writeString(getConfigPath(), GSON.toJson(this));
        } catch (IOException e) {
            Logger.error("Failed to write config file", e);
        }
    }

    private static Path getConfigPath() {
        return FMLPaths.CONFIGDIR.get().resolve("voxy-config.json");
    }

    public boolean isRenderingEnabled() {
        return VoxyCommon.isAvailable() && this.enabled && this.enableRendering;
    }
}
