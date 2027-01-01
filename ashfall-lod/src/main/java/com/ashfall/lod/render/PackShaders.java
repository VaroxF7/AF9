package com.ashfall.lod.render;

import com.mojang.blaze3d.vertex.VertexFormat;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Teaches the vertex shaders of shader packs to read {@link PackMesher} quads. Iris makes a version of a shader for every
 * vertex layout, so the shaders for the game's own chunks stay as they are.
 *
 * <p>In that version the inputs of the pack become variables, filled by the functions of {@code lod_pack_quad.glsl}. A quad
 * needs 20 bytes that way instead of 112 for four complete vertices.
 */
public final class PackShaders {

    /** On the class of Iris that holds the shaders, if the change to it worked. */
    public interface Changed {}

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/iris");
    private static final String HOLDER = "net.irisshaders.iris.pipeline.programs.ExtendedShader";
    private static final String UNPACK = "/assets/ashfall_lod/shaders/include/lod_pack_quad.glsl";
    private static final Pattern INPUT = Pattern.compile(
            "^[ \\t]*(?:layout\\s*\\([^)]*\\)\\s*)?(?:(?:flat|smooth|noperspective|centroid|highp|mediump|lowp)\\s+)*in\\s+(?:(?:highp|mediump|lowp)\\s+)?"
                    + "(\\w+)\\s+(\\w+(?:\\s*,\\s*\\w+)*)\\s*;", Pattern.MULTILINE);

    private static @Nullable Field sources;
    private static @Nullable String unpack;

    private PackShaders() {}

    /** @return whether this version of Iris lets the LOD have its own vertex layout */
    static boolean prepare() throws ReflectiveOperationException, IOException {
        Class<?> holder = Class.forName(HOLDER, false, PackShaders.class.getClassLoader());
        holder.getDeclaredMethod("inputSources", List.class);
        if (!Changed.class.isAssignableFrom(holder)) {
            return false;
        }
        Field field = holder.getDeclaredField("sources");
        field.setAccessible(true);
        unpack = readUnpack();
        sources = field;
        return true;
    }

    static String readUnpack() throws IOException {
        try (InputStream in = PackShaders.class.getResourceAsStream(UNPACK)) {
            if (in == null) {
                throw new IOException(UNPACK + " is missing");
            }
            // Iris still takes the old name here and renames it itself.
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("gl_VertexIndex", "gl_VertexID");
        }
    }

    public static boolean isLod(@Nullable List<VertexFormat> formats) {
        return sources != null && formats != null && formats.contains(LodPipelines.PACK_QUAD);
    }

    /**
     * @param holder the shaders of one program of the pack
     * @return its sources by stage, with a vertex shader that reads LOD quads, or {@code null} if that is not possible
     */
    public static @Nullable Map<Object, String> forLod(Object holder) {
        try {
            Map<Object, String> result = new HashMap<>();
            ((Map<?, ?>) sources.get(holder)).forEach((stage, source) ->
                    result.put(stage, stage.toString().equals("VERTEX") ? patch((String) source, unpack) : (String) source));
            return result;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Could not change a shader of the pack for the LOD", e);
            return null;
        }
    }

    static String patch(String source, String unpack) {
        Matcher input = INPUT.matcher(source);
        StringBuilder out = new StringBuilder();
        boolean first = true;
        while (input.find()) {
            StringBuilder variables = new StringBuilder();
            if (first) {
                first = false;
                variables.append("in uvec4 LodQuad;\nin uint LodQuadMore;\n").append(unpack);
            }
            String type = input.group(1);
            for (String name : input.group(2).split("\\s*,\\s*")) {
                variables.append(type).append(' ').append(name).append(" = ").append(value(type, name)).append(";\n");
            }
            input.appendReplacement(out, Matcher.quoteReplacement(variables.toString()));
        }
        if (first) {
            throw new IllegalArgumentException("vertex shader without inputs");
        }
        return input.appendTail(out).toString();
    }

    private static String value(String type, String name) {
        String plain = name.startsWith("iris_") ? name.substring(5) : name.startsWith("va") ? name.substring(2) : name;
        String value = switch (plain) {
            case "Position" -> "vec4(lod_position(), 1.0)";
            case "Color" -> "lod_color()";
            case "UV0" -> "vec4(lod_place(), 0.0, 1.0)";
            case "UV2" -> "vec4(lod_light(), 0.0, 1.0)";
            case "Normal" -> "vec4(lod_normal(), 0.0)";
            case "mc_Entity" -> "vec4(lod_block(), 0.0, 0.0, 1.0)";
            case "mc_midTexCoord" -> "vec4(lod_middle(), 0.0, 1.0)";
            case "at_tangent" -> "lod_tangent()";
            case "at_midBlock", "UV1", "Entity" -> "vec4(0.0, 0.0, 0.0, 1.0)";
            default -> null;
        };
        if (value == null) {
            return type + "(0)";
        }
        String parts = switch (type.charAt(type.length() - 1)) {
            case '4' -> "";
            case '3' -> ".xyz";
            case '2' -> ".xy";
            default -> ".x";
        };
        return type + "(" + value + parts + ")";
    }
}
