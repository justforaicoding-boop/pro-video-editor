package com.mendl.provideoeditor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.opengl.GLES20;
import android.opengl.GLUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

import java.io.IOException;
import java.io.InputStream;

@UnstableApi
public class ChromaKeyEffect implements GlEffect {

    private final int mode; // 0 = Green, 1 = Blue
    private final float sensitivity;
    private final float smoothness;
    private final int bgColor;
    @Nullable
    private final Uri bgImageUri;

    public ChromaKeyEffect(int mode, float sensitivity, float smoothness, int bgColor, @Nullable Uri bgImageUri) {
        this.mode = mode;
        this.sensitivity = sensitivity;
        this.smoothness = smoothness;
        this.bgColor = bgColor;
        this.bgImageUri = bgImageUri;
    }

    @NonNull
    @Override
    public GlShaderProgram toGlShaderProgram(@NonNull Context context, boolean useHdr)
            throws VideoFrameProcessingException {
        return new ChromaKeyShaderProgram(context, useHdr, mode, sensitivity, smoothness, bgColor, bgImageUri);
    }

    @Override
    public boolean isNoOp(int inputWidth, int inputHeight) {
        return false;
    }

    private static class ChromaKeyShaderProgram extends BaseGlShaderProgram {
        private static final String VERTEX_SHADER =
                "attribute vec4 aFramePosition;\n" +
                "varying vec2 vTexSamplingCoord;\n" +
                "void main() {\n" +
                "  gl_Position = aFramePosition;\n" +
                "  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);\n" +
                "}\n";

        private static final String FRAGMENT_SHADER =
                "precision mediump float;\n" +
                "uniform sampler2D uTexSampler;\n" +
                "uniform sampler2D uBgSampler;\n" +
                "uniform vec3 uKeyColor;\n" +
                "uniform vec3 uBgColor;\n" +
                "uniform float uSensitivity;\n" +
                "uniform float uSmoothness;\n" +
                "uniform float uUseBgImage;\n" +
                "varying vec2 vTexSamplingCoord;\n" +
                "void main() {\n" +
                "  vec4 fg = texture2D(uTexSampler, vTexSamplingCoord);\n" +
                "  float keyY = 0.299 * uKeyColor.r + 0.587 * uKeyColor.g + 0.114 * uKeyColor.b;\n" +
                "  float keyCr = 0.7132 * (uKeyColor.r - keyY);\n" +
                "  float keyCb = 0.5647 * (uKeyColor.b - keyY);\n" +
                "  float fgY = 0.299 * fg.r + 0.587 * fg.g + 0.114 * fg.b;\n" +
                "  float fgCr = 0.7132 * (fg.r - fgY);\n" +
                "  float fgCb = 0.5647 * (fg.b - fgY);\n" +
                "  float dist = distance(vec2(fgCr, fgCb), vec2(keyCr, keyCb));\n" +
                "  float mask = smoothstep(uSensitivity, uSensitivity + uSmoothness, dist);\n" +
                "  // Slight spill suppression for cleaner edges\n" +
                "  vec3 fgClean = fg.rgb;\n" +
                "  if (uKeyColor.g > uKeyColor.b) {\n" +
                "    float maxRB = max(fgClean.r, fgClean.b);\n" +
                "    if (fgClean.g > maxRB) { fgClean.g = mix(maxRB, fgClean.g, mask); }\n" +
                "  } else {\n" +
                "    float maxRG = max(fgClean.r, fgClean.g);\n" +
                "    if (fgClean.b > maxRG) { fgClean.b = mix(maxRG, fgClean.b, mask); }\n" +
                "  }\n" +
                "  vec2 bgCoord = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);\n" +
                "  vec3 bg = uUseBgImage > 0.5 ? texture2D(uBgSampler, bgCoord).rgb : uBgColor;\n" +
                "  gl_FragColor = vec4(mix(bg, fgClean, mask), fg.a);\n" +
                "}\n";

        private final GlProgram glProgram;
        private int bgTextureId = -1;
        private final boolean hasBgImage;

        ChromaKeyShaderProgram(Context context, boolean useHdr, int mode, float sensitivity,
                               float smoothness, int bgColor, @Nullable Uri bgImageUri)
                throws VideoFrameProcessingException {
            super(useHdr, 1);
            try {
                glProgram = new GlProgram(VERTEX_SHADER, FRAGMENT_SHADER);
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }

            // Key color: bright green or chroma blue
            float[] keyRgb = mode == 1
                    ? new float[]{0.05f, 0.25f, 0.92f}
                    : new float[]{0.05f, 0.88f, 0.12f};
            glProgram.setFloatsUniform("uKeyColor", keyRgb);

            float[] bgRgb = new float[]{
                    Color.red(bgColor) / 255f,
                    Color.green(bgColor) / 255f,
                    Color.blue(bgColor) / 255f
            };
            glProgram.setFloatsUniform("uBgColor", bgRgb);
            glProgram.setFloatUniform("uSensitivity", sensitivity);
            glProgram.setFloatUniform("uSmoothness", Math.max(0.01f, smoothness));

            Bitmap bgBitmap = loadScaledBitmap(context, bgImageUri);
            if (bgBitmap != null) {
                int[] tex = new int[1];
                GLES20.glGenTextures(1, tex, 0);
                bgTextureId = tex[0];
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bgTextureId);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bgBitmap, 0);
                bgBitmap.recycle();
                hasBgImage = true;
            } else {
                hasBgImage = false;
            }
            glProgram.setFloatUniform("uUseBgImage", hasBgImage ? 1.0f : 0.0f);
        }

        @Nullable
        private static Bitmap loadScaledBitmap(Context context, @Nullable Uri uri) {
            if (uri == null) return null;
            try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                if (is == null) return null;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = false;
                Bitmap raw = BitmapFactory.decodeStream(is, null, opts);
                if (raw == null) return null;
                int maxDim = 1080;
                int w = raw.getWidth();
                int h = raw.getHeight();
                if (w > maxDim || h > maxDim) {
                    float scale = Math.min((float) maxDim / w, (float) maxDim / h);
                    Bitmap scaled = Bitmap.createScaledBitmap(raw, Math.max(1, (int) (w * scale)),
                            Math.max(1, (int) (h * scale)), true);
                    raw.recycle();
                    return scaled;
                }
                return raw;
            } catch (IOException | SecurityException e) {
                return null;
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
                glProgram.use();
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0);
                if (hasBgImage && bgTextureId != -1) {
                    glProgram.setSamplerTexIdUniform("uBgSampler", bgTextureId, 1);
                } else {
                    glProgram.setSamplerTexIdUniform("uBgSampler", inputTexId, 1);
                }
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
                if (bgTextureId != -1) {
                    GLES20.glDeleteTextures(1, new int[]{bgTextureId}, 0);
                    bgTextureId = -1;
                }
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
        }
    }
}
