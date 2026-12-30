package com.pixlr.express;

import android.content.Context;
import android.graphics.Color;
import android.opengl.GLES20;

import androidx.annotation.NonNull;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

@UnstableApi
public class ProFxEffect implements GlEffect {

    public static final String[] FX_NAMES = {
        "None", "Blur", "Sharpen", "Vignette", "Grain",
        "Glow", "Glitch", "RGB Split", "Shake", "Wave",
        "Pixelate", "Kaleidoscope", "Mirror", "Swirl", "Zoom Blur",
        "Fisheye", "Edge", "Posterize", "DuoTone", "VHS",
        "Thermal"
    };

    public static final String[] MOTION_NAMES = {
        "None", "Zoom In", "Zoom Out", "Pan Left", "Pan Right",
        "Pan Up", "Pan Down", "KB In+R", "KB Out+L", "Pulse"
    };

    private final int fxIndex;
    private final float fxIntensity;
    private final int motionIndex;
    private final float motionAmount;
    private final float fadeInSec;
    private final float fadeOutSec;
    private final int fadeColor;
    private final float durationSec;

    public ProFxEffect(@NonNull ClipItem clip) {
        this.fxIndex = indexOf(FX_NAMES, clip.fxName);
        this.fxIntensity = Math.max(0f, Math.min(1f, clip.fxIntensity));
        this.motionIndex = indexOf(MOTION_NAMES, clip.motionName);
        this.motionAmount = Math.max(0.05f, Math.min(1f, clip.motionAmount));
        this.fadeInSec = Math.max(0f, clip.fadeInSec);
        this.fadeOutSec = Math.max(0f, clip.fadeOutSec);
        this.fadeColor = clip.fadeColor;
        this.durationSec = Math.max(0.25f, clip.getTrimmedDurationMs() / 1000f);
    }

    private static int indexOf(String[] arr, String val) {
        if (val == null) return 0;
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].equals(val)) return i;
        }
        return 0;
    }

    @NonNull
    @Override
    public GlShaderProgram toGlShaderProgram(@NonNull Context context, boolean useHdr)
            throws VideoFrameProcessingException {
        return new ProFxShaderProgram(
                useHdr, fxIndex, fxIntensity, motionIndex, motionAmount,
                fadeInSec, fadeOutSec, fadeColor, durationSec
        );
    }

    @Override
    public boolean isNoOp(int inputWidth, int inputHeight) {
        return fxIndex == 0 && motionIndex == 0 && fadeInSec <= 0.02f && fadeOutSec <= 0.02f;
    }

    private static class ProFxShaderProgram extends BaseGlShaderProgram {
        private static final String VERTEX_SHADER =
                "attribute vec4 aFramePosition;\n" +
                "varying vec2 vTexCoord;\n" +
                "void main() {\n" +
                "  gl_Position = aFramePosition;\n" +
                "  vTexCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);\n" +
                "}\n";

        private static final String FRAGMENT_SHADER =
                "precision mediump float;\n" +
                "uniform sampler2D uTexSampler;\n" +
                "uniform int uFx;\n" +
                "uniform float uIntensity;\n" +
                "uniform int uMotion;\n" +
                "uniform float uMotionAmt;\n" +
                "uniform float uFadeIn;\n" +
                "uniform float uFadeOut;\n" +
                "uniform vec3 uFadeColor;\n" +
                "uniform float uTime;\n" +
                "uniform float uDuration;\n" +
                "varying vec2 vTexCoord;\n" +
                "\n" +
                "float hash(vec2 p) {\n" +
                "  return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);\n" +
                "}\n" +
                "\n" +
                "vec2 applyMotion(vec2 uv, float p) {\n" +
                "  vec2 c = uv - 0.5;\n" +
                "  float a = uMotionAmt * 0.45;\n" +
                "  if (uMotion == 1) { // Zoom In\n" +
                "    float s = 1.0 + a * p;\n" +
                "    c /= s;\n" +
                "  } else if (uMotion == 2) { // Zoom Out\n" +
                "    float s = 1.0 + a * (1.0 - p);\n" +
                "    c /= s;\n" +
                "  } else if (uMotion == 3) { // Pan Left\n" +
                "    c /= (1.0 + a);\n" +
                "    c.x += a * 0.45 * (0.5 - p);\n" +
                "  } else if (uMotion == 4) { // Pan Right\n" +
                "    c /= (1.0 + a);\n" +
                "    c.x -= a * 0.45 * (0.5 - p);\n" +
                "  } else if (uMotion == 5) { // Pan Up\n" +
                "    c /= (1.0 + a);\n" +
                "    c.y -= a * 0.45 * (0.5 - p);\n" +
                "  } else if (uMotion == 6) { // Pan Down\n" +
                "    c /= (1.0 + a);\n" +
                "    c.y += a * 0.45 * (0.5 - p);\n" +
                "  } else if (uMotion == 7) { // KB In+R\n" +
                "    float s = 1.0 + a * (0.2 + p);\n" +
                "    c /= s;\n" +
                "    c.x -= a * 0.25 * (p - 0.5);\n" +
                "  } else if (uMotion == 8) { // KB Out+L\n" +
                "    float s = 1.0 + a * (1.2 - p);\n" +
                "    c /= s;\n" +
                "    c.x += a * 0.25 * (p - 0.5);\n" +
                "  } else if (uMotion == 9) { // Pulse\n" +
                "    float s = 1.0 + a * 0.4 * (0.5 + 0.5 * sin(uTime * 4.5));\n" +
                "    c /= s;\n" +
                "  }\n" +
                "  return clamp(c + 0.5, 0.0, 1.0);\n" +
                "}\n" +
                "\n" +
                "void main() {\n" +
                "  float p = clamp(uTime / max(0.25, uDuration), 0.0, 1.0);\n" +
                "  vec2 uv = applyMotion(vTexCoord, p);\n" +
                "  float amt = uIntensity;\n" +
                "  vec3 col = texture2D(uTexSampler, uv).rgb;\n" +
                "\n" +
                "  if (uFx == 1) { // Blur\n" +
                "    float r = 0.002 + amt * 0.012;\n" +
                "    vec3 sum = col * 0.20;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv + vec2(r, 0.0), 0.0, 1.0)).rgb * 0.12;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv - vec2(r, 0.0), 0.0, 1.0)).rgb * 0.12;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv + vec2(0.0, r), 0.0, 1.0)).rgb * 0.12;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv - vec2(0.0, r), 0.0, 1.0)).rgb * 0.12;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv + vec2(r, r), 0.0, 1.0)).rgb * 0.08;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv + vec2(-r, r), 0.0, 1.0)).rgb * 0.08;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv + vec2(r, -r), 0.0, 1.0)).rgb * 0.08;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv + vec2(-r, -r), 0.0, 1.0)).rgb * 0.08;\n" +
                "    col = sum;\n" +
                "  } else if (uFx == 2) { // Sharpen\n" +
                "    float r = 0.0025;\n" +
                "    vec3 n = texture2D(uTexSampler, clamp(uv + vec2(0.0, r), 0.0, 1.0)).rgb;\n" +
                "    vec3 s = texture2D(uTexSampler, clamp(uv - vec2(0.0, r), 0.0, 1.0)).rgb;\n" +
                "    vec3 e = texture2D(uTexSampler, clamp(uv + vec2(r, 0.0), 0.0, 1.0)).rgb;\n" +
                "    vec3 w = texture2D(uTexSampler, clamp(uv - vec2(r, 0.0), 0.0, 1.0)).rgb;\n" +
                "    float k = amt * 1.6;\n" +
                "    col = clamp(col * (1.0 + 4.0 * k) - (n + s + e + w) * k, 0.0, 1.0);\n" +
                "  } else if (uFx == 3) { // Vignette\n" +
                "    float d = distance(uv, vec2(0.5, 0.5));\n" +
                "    float v = smoothstep(0.85, 0.25, d * (0.7 + amt * 0.9));\n" +
                "    col *= v;\n" +
                "  } else if (uFx == 4) { // Grain\n" +
                "    float g = (hash(uv * 512.0 + uTime * 17.0) - 0.5) * amt * 0.45;\n" +
                "    col = clamp(col + g, 0.0, 1.0);\n" +
                "  } else if (uFx == 5) { // Glow\n" +
                "    float r = 0.008 * amt + 0.003;\n" +
                "    vec3 b = (texture2D(uTexSampler, clamp(uv + vec2(r, r), 0.0, 1.0)).rgb +\n" +
                "              texture2D(uTexSampler, clamp(uv + vec2(-r, r), 0.0, 1.0)).rgb +\n" +
                "              texture2D(uTexSampler, clamp(uv + vec2(r, -r), 0.0, 1.0)).rgb +\n" +
                "              texture2D(uTexSampler, clamp(uv + vec2(-r, -r), 0.0, 1.0)).rgb) * 0.25;\n" +
                "    col = clamp(col + max(b - 0.45, 0.0) * amt * 1.6, 0.0, 1.0);\n" +
                "  } else if (uFx == 6) { // Glitch\n" +
                "    float row = floor(uv.y * 24.0);\n" +
                "    float n = hash(vec2(row, floor(uTime * 12.0)));\n" +
                "    float shift = (n > 0.72) ? (n - 0.5) * 0.14 * amt : 0.0;\n" +
                "    float r = texture2D(uTexSampler, clamp(vec2(uv.x + shift + 0.01 * amt, uv.y), 0.0, 1.0)).r;\n" +
                "    float g = texture2D(uTexSampler, clamp(vec2(uv.x + shift, uv.y), 0.0, 1.0)).g;\n" +
                "    float b = texture2D(uTexSampler, clamp(vec2(uv.x + shift - 0.01 * amt, uv.y), 0.0, 1.0)).b;\n" +
                "    col = vec3(r, g, b);\n" +
                "  } else if (uFx == 7) { // RGB Split\n" +
                "    float off = 0.002 + amt * 0.024;\n" +
                "    float r = texture2D(uTexSampler, clamp(uv + vec2(off, 0.0), 0.0, 1.0)).r;\n" +
                "    float g = texture2D(uTexSampler, uv).g;\n" +
                "    float b = texture2D(uTexSampler, clamp(uv - vec2(off, 0.0), 0.0, 1.0)).b;\n" +
                "    col = vec3(r, g, b);\n" +
                "  } else if (uFx == 8) { // Shake\n" +
                "    float sx = sin(uTime * 42.0) * 0.025 * amt;\n" +
                "    float sy = cos(uTime * 37.0) * 0.025 * amt;\n" +
                "    col = texture2D(uTexSampler, clamp(uv + vec2(sx, sy), 0.0, 1.0)).rgb;\n" +
                "  } else if (uFx == 9) { // Wave\n" +
                "    vec2 wuv = uv;\n" +
                "    wuv.x += sin(uv.y * 18.0 + uTime * 5.0) * 0.03 * amt;\n" +
                "    wuv.y += cos(uv.x * 16.0 + uTime * 4.0) * 0.015 * amt;\n" +
                "    col = texture2D(uTexSampler, clamp(wuv, 0.0, 1.0)).rgb;\n" +
                "  } else if (uFx == 10) { // Pixelate\n" +
                "    float cells = mix(140.0, 18.0, amt);\n" +
                "    vec2 puv = floor(uv * cells) / cells;\n" +
                "    col = texture2D(uTexSampler, clamp(puv, 0.0, 1.0)).rgb;\n" +
                "  } else if (uFx == 11) { // Kaleidoscope\n" +
                "    vec2 c = uv - 0.5;\n" +
                "    float ang = atan(c.y, c.x);\n" +
                "    float rad = length(c);\n" +
                "    float seg = 6.28318 / max(3.0, floor(4.0 + amt * 6.0));\n" +
                "    ang = mod(ang, seg);\n" +
                "    ang = abs(ang - seg * 0.5);\n" +
                "    vec2 kuv = vec2(cos(ang), sin(ang)) * rad + 0.5;\n" +
                "    col = texture2D(uTexSampler, clamp(kuv, 0.0, 1.0)).rgb;\n" +
                "  } else if (uFx == 12) { // Mirror\n" +
                "    vec2 muv = uv;\n" +
                "    if (muv.x > 0.5) muv.x = 1.0 - muv.x;\n" +
                "    if (amt > 0.65 && muv.y > 0.5) muv.y = 1.0 - muv.y;\n" +
                "    col = texture2D(uTexSampler, muv).rgb;\n" +
                "  } else if (uFx == 13) { // Swirl\n" +
                "    vec2 c = uv - 0.5;\n" +
                "    float d = length(c);\n" +
                "    float radius = 0.5;\n" +
                "    if (d < radius) {\n" +
                "      float percent = (radius - d) / radius;\n" +
                "      float theta = percent * percent * amt * 5.0;\n" +
                "      float s = sin(theta);\n" +
                "      float cs = cos(theta);\n" +
                "      c = vec2(dot(c, vec2(cs, -s)), dot(c, vec2(s, cs)));\n" +
                "    }\n" +
                "    col = texture2D(uTexSampler, clamp(c + 0.5, 0.0, 1.0)).rgb;\n" +
                "  } else if (uFx == 14) { // Zoom Blur\n" +
                "    vec2 dir = (uv - 0.5) * amt * 0.09;\n" +
                "    vec3 sum = vec3(0.0);\n" +
                "    sum += texture2D(uTexSampler, clamp(uv, 0.0, 1.0)).rgb * 0.25;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv - dir * 0.35, 0.0, 1.0)).rgb * 0.25;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv - dir * 0.70, 0.0, 1.0)).rgb * 0.25;\n" +
                "    sum += texture2D(uTexSampler, clamp(uv - dir * 1.05, 0.0, 1.0)).rgb * 0.25;\n" +
                "    col = sum;\n" +
                "  } else if (uFx == 15) { // Fisheye\n" +
                "    vec2 c = uv * 2.0 - 1.0;\n" +
                "    float d = length(c);\n" +
                "    float k = amt * 0.7;\n" +
                "    vec2 fuv = c * (1.0 + k * d * d) / (1.0 + k);\n" +
                "    col = texture2D(uTexSampler, clamp(fuv * 0.5 + 0.5, 0.0, 1.0)).rgb;\n" +
                "  } else if (uFx == 16) { // Edge\n" +
                "    float r = 0.0025;\n" +
                "    vec3 c0 = texture2D(uTexSampler, clamp(uv + vec2(r, 0.0), 0.0, 1.0)).rgb;\n" +
                "    vec3 c1 = texture2D(uTexSampler, clamp(uv - vec2(r, 0.0), 0.0, 1.0)).rgb;\n" +
                "    vec3 c2 = texture2D(uTexSampler, clamp(uv + vec2(0.0, r), 0.0, 1.0)).rgb;\n" +
                "    vec3 c3 = texture2D(uTexSampler, clamp(uv - vec2(0.0, r), 0.0, 1.0)).rgb;\n" +
                "    float edge = length(c0 - c1) + length(c2 - c3);\n" +
                "    col = mix(col, vec3(edge * 2.8), amt);\n" +
                "  } else if (uFx == 17) { // Posterize\n" +
                "    float levels = mix(14.0, 3.0, amt);\n" +
                "    col = floor(col * levels) / levels;\n" +
                "  } else if (uFx == 18) { // DuoTone\n" +
                "    float lum = dot(col, vec3(0.299, 0.587, 0.114));\n" +
                "    vec3 duo = mix(vec3(0.14, 0.08, 0.42), vec3(0.0, 0.88, 0.85), lum);\n" +
                "    col = mix(col, duo, amt);\n" +
                "  } else if (uFx == 19) { // VHS\n" +
                "    float scan = sin(uv.y * 420.0) * 0.08 * amt;\n" +
                "    float off = 0.006 * amt;\n" +
                "    float r = texture2D(uTexSampler, clamp(uv + vec2(off, 0.0), 0.0, 1.0)).r;\n" +
                "    float g = texture2D(uTexSampler, uv).g;\n" +
                "    float b = texture2D(uTexSampler, clamp(uv - vec2(off, 0.0), 0.0, 1.0)).b;\n" +
                "    float noise = (hash(uv * 220.0 + uTime * 23.0) - 0.5) * 0.12 * amt;\n" +
                "    col = clamp(vec3(r, g, b) + scan + noise, 0.0, 1.0);\n" +
                "  } else if (uFx == 20) { // Thermal\n" +
                "    float lum = dot(col, vec3(0.299, 0.587, 0.114));\n" +
                "    vec3 tcol;\n" +
                "    if (lum < 0.33) tcol = mix(vec3(0.0, 0.0, 0.55), vec3(0.75, 0.0, 0.85), lum * 3.0);\n" +
                "    else if (lum < 0.66) tcol = mix(vec3(0.75, 0.0, 0.85), vec3(1.0, 0.45, 0.0), (lum - 0.33) * 3.0);\n" +
                "    else tcol = mix(vec3(1.0, 0.45, 0.0), vec3(1.0, 1.0, 0.2), (lum - 0.66) * 3.0);\n" +
                "    col = mix(col, tcol, amt);\n" +
                "  }\n" +
                "\n" +
                "  // Fade In / Fade Out\n" +
                "  float fade = 1.0;\n" +
                "  if (uFadeIn > 0.02 && uTime < uFadeIn) {\n" +
                "    fade = min(fade, clamp(uTime / uFadeIn, 0.0, 1.0));\n" +
                "  }\n" +
                "  if (uFadeOut > 0.02 && uTime > (uDuration - uFadeOut)) {\n" +
                "    fade = min(fade, clamp((uDuration - uTime) / uFadeOut, 0.0, 1.0));\n" +
                "  }\n" +
                "  col = mix(uFadeColor, col, fade);\n" +
                "\n" +
                "  gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);\n" +
                "}\n";

        private final GlProgram glProgram;
        private final int fxIndex;
        private final float fxIntensity;
        private final int motionIndex;
        private final float motionAmount;
        private final float fadeInSec;
        private final float fadeOutSec;
        private final float durationSec;
        private final float[] fadeColorRgb;

        ProFxShaderProgram(boolean useHdr, int fxIndex, float fxIntensity,
                           int motionIndex, float motionAmount,
                           float fadeInSec, float fadeOutSec, int fadeColor, float durationSec)
                throws VideoFrameProcessingException {
            super(useHdr, 1);
            this.fxIndex = fxIndex;
            this.fxIntensity = fxIntensity;
            this.motionIndex = motionIndex;
            this.motionAmount = motionAmount;
            this.fadeInSec = fadeInSec;
            this.fadeOutSec = fadeOutSec;
            this.durationSec = durationSec;
            this.fadeColorRgb = new float[]{
                    Color.red(fadeColor) / 255f,
                    Color.green(fadeColor) / 255f,
                    Color.blue(fadeColor) / 255f
            };
            try {
                glProgram = new GlProgram(VERTEX_SHADER, FRAGMENT_SHADER);
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
        }

        @NonNull
        @Override
        public Size configure(int inputWidth, int inputHeight) {
            return new Size(inputWidth, inputHeight);
        }

        @Override
        public void drawFrame(int inputTexId, long presentationTimeUs)
                throws VideoFrameProcessingException {
            try {
                float timeSec = Math.max(0f, presentationTimeUs / 1_000_000f);
                glProgram.use();
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0);
                glProgram.setIntUniform("uFx", fxIndex);
                glProgram.setFloatUniform("uIntensity", fxIntensity);
                glProgram.setIntUniform("uMotion", motionIndex);
                glProgram.setFloatUniform("uMotionAmt", motionAmount);
                glProgram.setFloatUniform("uFadeIn", fadeInSec);
                glProgram.setFloatUniform("uFadeOut", fadeOutSec);
                glProgram.setFloatsUniform("uFadeColor", fadeColorRgb);
                glProgram.setFloatUniform("uTime", timeSec);
                glProgram.setFloatUniform("uDuration", durationSec);
                glProgram.setBufferAttribute(
                        "aFramePosition",
                        GlUtil.getNormalizedCoordinateBounds(),
                        GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE);
                glProgram.bindAttributesAndUniforms();
                GLES20.glClearColor(0f, 0f, 0f, 1f);
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
                GlUtil.checkGlError();
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e, presentationTimeUs);
            }
        }

        @Override
        public void release() throws VideoFrameProcessingException {
            super.release();
            try {
                glProgram.delete();
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
        }
    }
}
