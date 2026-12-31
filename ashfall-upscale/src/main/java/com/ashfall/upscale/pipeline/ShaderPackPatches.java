package com.ashfall.upscale.pipeline;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lets a temporal upscaler take the place of a shader pack's own temporal anti-aliasing.
 *
 * <p>Packs like Complementary and Bliss already move the camera a little each frame and average the frames.
 * The average is a soft picture at the low resolution, in which an upscaler finds no extra detail. The patched
 * pack uses the camera offset of the upscaler instead of its own, and skips the averaging and sharpening. All
 * of it hangs on the {@link #UNIFORM} uniform: while that is zero, the pack draws exactly as before.
 */
public final class ShaderPackPatches {

    /** xy: camera offset in half render pixels, the unit of the packs' own tables; z: 1 while in use. */
    public static final String UNIFORM = "ashfallUpscaleJitter";

    private static final String ACTIVE = UNIFORM + ".z > 0.5";
    private static final String DECLARATION = """
            #ifndef ASHFALL_UPSCALE_JITTER
            #define ASHFALL_UPSCALE_JITTER
            uniform vec4 %s;
            #endif
            """.formatted(UNIFORM);

    // Complementary
    private static final Pattern JITTER_FUNCTION = function("vec2 TAAJitter\\(vec2 coord, float w\\)");
    private static final Pattern DO_TAA = function("void DoTAA\\(inout vec3 color, inout vec3 temp, float z1\\)");
    private static final Pattern FXAA = function("void FXAA311\\(inout vec3 color\\)");
    private static final Pattern SHARPEN = function("void SharpenImage\\(inout vec3 color, vec2 texCoordM\\)");
    // Bliss and other packs built on Chocapic13's
    private static final Pattern JITTER_TABLE = Pattern.compile("(?m)^[ \\t]*const vec2\\[8\\] offsets = vec2\\[8\\]\\(");
    private static final Pattern JITTER_USE = Pattern.compile("(?<!\\w)offsets\\[framemod8\\]");
    private static final Pattern COMPUTE_TAA = function("vec4 computeTAA\\(vec2 texcoord, bool hand\\)");
    private static final Pattern CAS = function("vec3 contrastAdaptiveSharpening\\(vec3 color, vec2 texcoord\\)");

    /** Which parts of a pack's anti-aliasing were found. */
    public enum Style { COMPLEMENTARY, CHOCAPIC }

    private boolean complementaryJitter;
    private boolean complementaryResolve;
    private boolean chocapicJitter;
    private boolean chocapicResolve;

    private static Pattern function(String signature) {
        return Pattern.compile("(?m)^[ \\t]*" + signature + "\\s*\\{");
    }

    /** The kind of pack whose files went through {@link #patch}, or null if it cannot be taken over. */
    public Style style() {
        if (complementaryJitter && complementaryResolve) {
            return Style.COMPLEMENTARY;
        }
        return chocapicJitter && chocapicResolve ? Style.CHOCAPIC : null;
    }

    /** Patches one source file of a pack; files without anti-aliasing come back unchanged. */
    public String patch(String source) {
        String result = source;
        String next = prologue(result, JITTER_FUNCTION,
                "if (" + ACTIVE + ") return coord + " + UNIFORM + ".xy * (w / vec2(viewWidth, viewHeight));");
        complementaryJitter |= next != result;
        result = next;

        next = prologue(result, DO_TAA, "if (" + ACTIVE + ") { temp = color; return; }");
        complementaryResolve |= next != result;
        result = next;

        result = prologue(result, FXAA, "if (" + ACTIVE + ") return;");
        result = prologue(result, SHARPEN, "if (" + ACTIVE + ") return;");

        next = prologue(result, COMPUTE_TAA,
                "if (" + ACTIVE + ") return vec4(texelFetch2D(colortex3, ivec2(gl_FragCoord.xy), 0).rgb, 1.0);");
        chocapicResolve |= next != result;
        result = next;

        result = prologue(result, CAS, "if (" + ACTIVE + ") return color;");

        if (JITTER_TABLE.matcher(result).find()) {
            chocapicJitter = true;
            result = JITTER_TABLE.matcher(result)
                    .replaceFirst(match -> Matcher.quoteReplacement(DECLARATION + match.group()));
        }
        result = JITTER_USE.matcher(result).replaceAll("(" + ACTIVE + " ? " + UNIFORM + ".xy : offsets[framemod8])");
        return result;
    }

    private static String prologue(String source, Pattern function, String statement) {
        Matcher matcher = function.matcher(source);
        return matcher.find()
                ? source.substring(0, matcher.start()) + DECLARATION + matcher.group() + "\n    " + statement
                        + source.substring(matcher.end())
                : source;
    }
}
