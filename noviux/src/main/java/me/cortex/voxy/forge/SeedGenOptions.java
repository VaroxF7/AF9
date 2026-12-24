package me.cortex.voxy.forge;

import com.google.common.collect.ImmutableList;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.util.HardwareProfile;
import me.cortex.voxy.seedgen.gpu.GroundAhead;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig.GiveWay;
import me.cortex.voxy.seedgen.gpu.SeedGpu;
import me.cortex.voxy.seedgen.voxy.AutoFill;
import me.cortex.voxy.seedgen.voxy.FillProgress;
import me.cortex.voxy.seedgen.voxy.SeedFill;
import me.jellysquid.mods.sodium.client.gui.options.OptionGroup;
import me.jellysquid.mods.sodium.client.gui.options.OptionImpact;
import me.jellysquid.mods.sodium.client.gui.options.OptionImpl;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import me.jellysquid.mods.sodium.client.gui.options.control.CyclingControl;
import me.jellysquid.mods.sodium.client.gui.options.control.SliderControl;
import me.jellysquid.mods.sodium.client.gui.options.control.TickBoxControl;
import me.jellysquid.mods.sodium.client.gui.options.storage.OptionStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** The SeedGen page of the video settings. A running fill takes over changed settings when they are applied; what it stored stays. */
final class SeedGenOptions {
    private SeedGenOptions() {}

    private enum Action { START, STOP, PREGENERATE, REBUILD }

    /** what a tick box asked for, done after all changed settings are in the configuration */
    private static Action asked;

    private static final OptionStorage<VoxySeedGenConfig> STORAGE = new OptionStorage<>() {
        @Override
        public VoxySeedGenConfig getData() {
            return VoxySeedGenConfig.get();
        }

        @Override
        public void save() {
            VoxySeedGenConfig config = VoxySeedGenConfig.get();
            config.save();
            Action action = asked;
            asked = null;
            if (action == null) {
                SeedFill.settingsChanged();
                return;
            }
            switch (action) {
                case START -> say(SeedFill.start(config.fillRadius));
                case STOP -> SeedFill.stop();
                case PREGENERATE -> say(SeedFill.pregen(chunksIn(config.pregenRadius)));
                case REBUILD -> {
                    FillProgress.forget();
                    say(SeedFill.start(config.fillRadius));
                }
            }
        }
    };

    private static void say(Component message) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(message, false);
    }

    private static long chunksIn(int radius) {
        return Math.round(Math.PI * radius * radius);
    }

    private static Component t(String text) {
        return Component.literal(text);
    }

    private static OptionImpl<VoxySeedGenConfig, Boolean> tick(String name, String tip, OptionImpact impact, BiConsumer<VoxySeedGenConfig, Boolean> set, Function<VoxySeedGenConfig, Boolean> get) {
        return OptionImpl.createBuilder(Boolean.class, STORAGE).setName(t(name)).setTooltip(t(tip)).setControl(TickBoxControl::new).setBinding(set, get).setImpact(impact).build();
    }

    private static OptionImpl<VoxySeedGenConfig, Boolean> action(String name, String tip, Action action) {
        return tick(name, tip, OptionImpact.VARIES, (config, on) -> { if (on) asked = action; }, config -> false);
    }

    private static OptionImpl<VoxySeedGenConfig, Integer> slider(String name, String tip, int min, int max, int step, IntFunction<String> shown, BiConsumer<VoxySeedGenConfig, Integer> set, Function<VoxySeedGenConfig, Integer> get) {
        return OptionImpl.createBuilder(Integer.class, STORAGE).setName(t(name)).setTooltip(t(tip)).setControl(option -> new SliderControl(option, min, max, step, value -> t(shown.apply(value))))
                .setBinding(set, config -> {
                    int value = Math.max(min, Math.min(max, get.apply(config)));
                    return value - (value - min) % step;
                }).setImpact(OptionImpact.VARIES).build();
    }

    private static <E extends Enum<E>> OptionImpl<VoxySeedGenConfig, E> choice(String name, String tip, Class<E> type, Component[] names, BiConsumer<VoxySeedGenConfig, E> set, Function<VoxySeedGenConfig, E> get) {
        return OptionImpl.createBuilder(type, STORAGE).setName(t(name)).setTooltip(t(tip)).setControl(option -> new CyclingControl<>(option, type, names)).setBinding(set, get).setImpact(OptionImpact.VARIES).build();
    }

    static OptionPage page() {
        var run = new OptionGroup.Builder()
                .add(tick("Fill LODs from the world seed", "Builds the LODs around you from the world's seed, without visiting the chunks: terrain, trees, plants, rivers and structures as the real chunks have them. "
                                + "It runs on your computer only and asks nothing of a server. Tick to start, untick to stop: no new land is built then, what is there still gets finer as you come closer (/voxy seedgen stop ends that too).", OptionImpact.VARIES,
                        (config, on) -> asked = on ? Action.START : Action.STOP, config -> SeedFill.filling()))
                .add(tick("Start by itself", "Starts filling when you join a world whose seed is known: your own Novigen worlds, and servers that share their seed. Stopping it by hand keeps it off until you join again.",
                        OptionImpact.VARIES, (config, on) -> {
                            config.autoFill = on;
                            if (on) AutoFill.restart();
                        }, config -> config.autoFill))
                .add(tick("Keep up as you move", "The filled circle moves with you. Off: only the circle around the place where the fill started is built.", OptionImpact.VARIES,
                        (config, on) -> config.continuous = on, config -> config.continuous))
                .add(tick("Show progress", "A line at the top of the screen with the chunks that are done and how many are built per second, while there is something to build.", OptionImpact.LOW,
                        (config, on) -> {
                            VoxyConfig.CONFIG.seedgenIndicator = on;
                            VoxyConfig.CONFIG.save();
                        }, config -> VoxyConfig.CONFIG.seedgenIndicator))
                .build();

        var reach = new OptionGroup.Builder()
                .add(slider("Radius", "How far around you LODs are built. Nothing is built further than the LOD render distance on the Noviux page, raise that too.", 16, 1024, 16, value -> value + " chunks",
                        (config, value) -> config.fillRadius = value, config -> config.fillRadius))
                .add(tick("Store detail by distance", "On: far terrain is stored with the detail it is seen with, and gets finer when you come closer. Every chunk is worked out in full either way, so it looks the same. "
                                + "Off: everything is stored block for block at once, which takes several times the disk space but never has to be built twice.", OptionImpact.VARIES,
                        (config, on) -> config.detailByDistance = on, config -> config.detailByDistance))
                .build();

        var pregen = new OptionGroup.Builder()
                .add(slider("Pregenerate: radius", "The size of the circle that 'Pregenerate now' builds. It may be larger than the LOD render distance, the rest is stored until you raise that.", 16, 1024, 16,
                        value -> String.format(java.util.Locale.ROOT, "%d (%,d chunks)", value, chunksIn(value)), (config, value) -> config.pregenRadius = value, config -> config.pregenRadius))
                .add(tick("Pregenerate: store every block", "Stores the whole circle block for block, so nothing has to be built again when you fly over it. Takes several times the disk space.", OptionImpact.VARIES,
                        (config, on) -> config.pregenFullDetail = on, config -> config.pregenFullDetail))
                .add(action("Pregenerate now", "Tick and apply: builds the circle around you as fast as your computer can, with nearly all processor threads. Best done while you wait.", Action.PREGENERATE))
                .add(action("Build everything again", "Tick and apply: builds all LODs that came from the seed once more. LODs of chunks you visited stay.", Action.REBUILD))
                .build();

        String gpu = SeedGpu.lastKnown();
        String hardware = HardwareProfile.get().describe();
        int auto = HardwareProfile.get().fillThreads();
        var speed = new OptionGroup.Builder()
                .add(slider("Processor threads", "How many threads build LODs. Far left: chosen for your processor (" + hardware + "), more of them while you pregenerate.", 0, VoxySeedGenConfig.maxThreads(), 1,
                        value -> value == 0 ? "Auto (" + auto + ")" : String.valueOf(value), (config, value) -> config.threads = value, config -> config.threads))
                .add(choice("When the game needs the processor", "What SeedGen does while the game loads or generates real chunks. Keep going: fastest LODs, real chunks appear later. Share: it waits a moment for each piece. "
                                + "Wait: real chunks always come first.", GiveWay.class, new Component[]{t("Keep going"), t("Share"), t("Wait")},
                        (config, value) -> config.giveWay = value, config -> config.giveWay))
                .add(tick("Use the graphics card", "The graphics card works out the height and biomes of the terrain. The result is the same in every bit, which is tested each time the game starts; if it is not, the processor does it. "
                                + "Works with AMD, Nvidia and Intel cards. SeedGen measures while it works whether that is faster than the processor alone and uses the faster one (" + GroundAhead.choice() + "). Now: " + gpu, OptionImpact.VARIES, (config, on) -> config.gpuFill = on, config -> config.gpuFill))
                .add(slider("Memory for neighbouring chunks", "Finished chunks are kept for the ones next to them, which need them for trees and light. More saves work, too much leaves too little for the game. Far left: a twelfth of the game's memory.",
                        0, 4096, 128, value -> value == 0 ? "Auto" : value + " MB", (config, value) -> config.memoryMb = value, config -> config.memoryMb))
                .build();

        var content = new OptionGroup.Builder()
                .add(tick("Structures", "Villages, ruins and everything else the world places. Off builds the LODs again without them.", OptionImpact.LOW,
                        (config, on) -> config.structures = on, config -> config.structures))
                .add(tick("Other worlds: trees", "Only for dimensions that are not made by Novigen, where trees are drawn like the real ones but not in the same places.", OptionImpact.LOW,
                        (config, on) -> config.trees = on, config -> config.trees))
                .add(tick("Other worlds: plants", "Only for dimensions that are not made by Novigen: grass, flowers and other ground cover.", OptionImpact.LOW,
                        (config, on) -> config.foliage = on, config -> config.foliage))
                .add(tick("Other worlds: ice and water features", "Only for dimensions that are not made by Novigen: icebergs and frozen water.", OptionImpact.LOW,
                        (config, on) -> config.waterFeatures = on, config -> config.waterFeatures))
                .add(tick("Other worlds: allow changed world generation", "Some mods (TerraBlender, Tectonic and others) change the terrain in ways SeedGen cannot repeat. On: it builds LODs there anyway, and they will not match.", OptionImpact.VARIES,
                        (config, on) -> config.allowAlteredWorldgen = on, config -> config.allowAlteredWorldgen))
                .build();

        var server = new OptionGroup.Builder()
                .add(tick("Share the seed with players who join", "When you host a world, the players in it get its seed, so their SeedGen can build the same LODs. They could look up the seed with it.", OptionImpact.LOW,
                        (config, on) -> config.shareSeedWithPlayers = on, config -> config.shareSeedWithPlayers))
                .build();

        return new OptionPage(t("Noviux SeedGen"), ImmutableList.of(run, reach, pregen, speed, content, server));
    }
}
