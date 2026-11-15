package me.cortex.voxy.common;

import me.cortex.voxy.commonImpl.VoxyCommon;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class Logger {
    public static boolean INSERT_CLASS = true;
    public static boolean SHUTUP = false;
    public static boolean SHUTUP_INFO = false;
    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger("Voxy");


    private static String callClsName() {
        String className = "";
        if (INSERT_CLASS) {
            var stackEntry = new Throwable().getStackTrace()[2];
            className = stackEntry.getClassName();
            var builder = new StringBuilder();
            var parts = className.split("\\.");
            for (int i = 0; i < parts.length; i++) {
                var part = parts[i];
                if (i < parts.length-1) {//-2
                    builder.append(part.charAt(0)).append(part.charAt(part.length()-1));
                } else {
                    builder.append(part);
                }
                if (i!=parts.length-1) {
                    builder.append(".");
                }
            }
            className = builder.toString();
        }
        return className;
    }

    public static void error(Object... args) {
        if (SHUTUP) {
            return;
        }
        Throwable throwable = null;
        for (var i : args) {
            if (i instanceof Throwable) {
                throwable = (Throwable) i;
            }
        }

        String error = (INSERT_CLASS?("["+callClsName()+"]: "):"") + Stream.of(args).map(Logger::objToString).collect(Collectors.joining(" "));
        LOGGER.error(error, throwable);
        //Noviux: errors no longer go to the chat HUD (upstream Voxy printed every error there); see the Noviux diagnostics screen
        record("ERROR", error, throwable);
    }

    /**
     * Client check that must NOT touch VoxyCommon: its static init runs Serialization.init(), and a log line written before Forge's mod list exists (Oculus loads the
     * shader pack, and with it the Voxy patch, during RenderSystem init) made the config class scan fail, so the LOD storage config was reset to default.
     */
    private static boolean onClient() {
        try {
            return net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient();
        } catch (Throwable t) {
            return false;
        }
    }

    private static void record(String level, String text, Throwable throwable) {
        try {
            if (onClient()) {
                me.cortex.voxy.forge.NoviuxDiagnostics.record(level, throwable == null ? text : text + " (" + throwable + ")");
            }
        } catch (Throwable ignored) {}
    }

    /** periodic stats lines ("voxy stats: ...", "voxy gpu ms ...") are kept (latest only) for the diagnostics screen */
    private static void liveStat(String line) {
        try {
            int i = line.indexOf("voxy ");
            if (i < 0 || i > 60 || !onClient()) return;
            String text = line.substring(i);
            if (text.startsWith("voxy stats") || text.startsWith("voxy gpu") || text.startsWith("voxy frame") || text.startsWith("voxy pipeline")) {
                String[] words = text.split("[ :(]+", 4);
                String key = words.length >= 3 ? words[0] + " " + words[1] + " " + words[2] : text;
                me.cortex.voxy.forge.NoviuxDiagnostics.live(key, text);
            }
        } catch (Throwable ignored) {}
    }

    public static void showInHUD(String msg) {
        var instance = Minecraft.getInstance();
        if (instance != null) {
            instance.executeIfPossible(() -> {
                var player = Minecraft.getInstance().player;
                if (player != null) instance.gui.getChat().addMessage(Component.literal(msg));
            });
        }
    }

    public static void warn(Object... args) {
        if (SHUTUP) {
            return;
        }
        Throwable throwable = null;
        for (var i : args) {
            if (i instanceof Throwable) {
                throwable = (Throwable) i;
            }
        }
        String warnText = (INSERT_CLASS?("["+callClsName()+"]: "):"") + Stream.of(args).map(Logger::objToString).collect(Collectors.joining(" "));
        LOGGER.warn(warnText, throwable);
        record("WARN", warnText, throwable);
    }

    public static String info(Object... args) {
        if (SHUTUP||SHUTUP_INFO) {
            return "";
        }
        Throwable throwable = null;
        for (var i : args) {
            if (i instanceof Throwable) {
                throwable = (Throwable) i;
            }
        }
        var val = (INSERT_CLASS?("["+callClsName()+"]: "):"") + Stream.of(args).map(Logger::objToString).collect(Collectors.joining(" "));
        LOGGER.info(val, throwable);
        liveStat(val);
        return val;
    }

    private static String objToString(Object obj) {
        if (obj == null) {
            return "NULL";
        }
        if (obj.getClass().isArray()) {
            return Arrays.deepToString((Object[]) obj);
        }
        return obj.toString();
    }
}
