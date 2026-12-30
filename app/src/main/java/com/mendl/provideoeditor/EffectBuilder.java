package com.mendl.provideoeditor;

import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import androidx.annotation.NonNull;
import androidx.media3.common.Effect;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.SonicAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.Contrast;
import androidx.media3.effect.HslAdjustment;
import androidx.media3.effect.OverlayEffect;
import androidx.media3.effect.OverlaySettings;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.RgbMatrix;
import androidx.media3.effect.ScaleAndRotateTransformation;
import androidx.media3.effect.TextOverlay;
import androidx.media3.effect.TextureOverlay;
import androidx.media3.transformer.Effects;

import com.google.common.collect.ImmutableList;

import java.util.ArrayList;
import java.util.List;

@UnstableApi
public final class EffectBuilder {

    private EffectBuilder() {}

    public static List<Effect> buildVideoEffects(@NonNull ClipItem clip,
                                                 float aspectRatio,
                                                 boolean includeTextOverlay) {
        List<Effect> effects = new ArrayList<>();

        // 1. Chroma Key (Green Screen) first on raw frame
        if (clip.chromaEnabled) {
            effects.add(new ChromaKeyEffect(
                    clip.chromaMode,
                    clip.chromaSensitivity,
                    clip.chromaSmoothness,
                    clip.chromaBgColor,
                    clip.chromaBgImageUri
            ));
        }

        // 2. Color filter preset
        if (clip.filterName != null && !"Original".equals(clip.filterName)) {
            RgbMatrix matrix = FilterPreset.getMatrix(clip.filterName);
            if (matrix != null) {
                effects.add(matrix);
            }
        }

        // 3. Contrast (-1f .. 1f)
        if (Math.abs(clip.contrast) > 0.5f) {
            float c = Math.max(-1f, Math.min(1f, clip.contrast / 100f));
            effects.add(new Contrast(c));
        }

        // 4. Brightness (lightness) & Saturation (-100f .. 100f)
        if (Math.abs(clip.brightness) > 0.5f || Math.abs(clip.saturation) > 0.5f) {
            HslAdjustment hsl = new HslAdjustment.Builder()
                    .adjustLightness(Math.max(-100f, Math.min(100f, clip.brightness * 0.65f)))
                    .adjustSaturation(Math.max(-100f, Math.min(100f, clip.saturation)))
                    .build();
            effects.add(hsl);
        }

        // 5. Pro FX + Motion (Ken Burns / Pan & Zoom) + Fade In / Out
        if (clip.hasProFx()) {
            effects.add(new ProFxEffect(clip));
        }

        // 6. Rotate & Flip
        if (clip.rotationDeg != 0 || clip.flipH || clip.flipV) {
            ScaleAndRotateTransformation.Builder t = new ScaleAndRotateTransformation.Builder()
                    .setRotationDegrees((float) -clip.rotationDeg);
            t.setScale(clip.flipH ? -1f : 1f, clip.flipV ? -1f : 1f);
            effects.add(t.build());
        }

        // 7. Aspect ratio presentation
        if (aspectRatio > 0f) {
            effects.add(Presentation.createForAspectRatio(aspectRatio, Presentation.LAYOUT_SCALE_TO_FIT));
        }

        // 8. Text overlay (for export; live preview uses TextView overlay for instant feedback)
        if (includeTextOverlay && clip.textOverlay != null && !clip.textOverlay.trim().isEmpty()) {
            String text = clip.textOverlay.trim();
            SpannableString span = new SpannableString(text);
            span.setSpan(new ForegroundColorSpan(clip.textColor), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new StyleSpan(Typeface.BOLD), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new AbsoluteSizeSpan((int) Math.max(16, clip.textSizeSp * 2.2f)), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            float yAnchor;
            if (clip.textPosition == 0) {
                yAnchor = 0.72f;  // Top
            } else if (clip.textPosition == 1) {
                yAnchor = 0.0f;   // Center
            } else {
                yAnchor = -0.72f; // Bottom
            }

            OverlaySettings settings = new OverlaySettings.Builder()
                    .setBackgroundFrameAnchor(0f, yAnchor)
                    .setOverlayFrameAnchor(0f, 0f)
                    .build();

            TextureOverlay textOverlay = TextOverlay.createStaticTextOverlay(span, settings);
            effects.add(new OverlayEffect(ImmutableList.of(textOverlay)));
        }

        return effects;
    }

    public static Effects buildExportEffects(@NonNull ClipItem clip, float aspectRatio) {
        List<Effect> videoEffects = buildVideoEffects(clip, aspectRatio, true);
        List<AudioProcessor> audioProcessors = new ArrayList<>();
        if (Math.abs(clip.speed - 1.0f) > 0.05f && !clip.muted) {
            SonicAudioProcessor sonic = new SonicAudioProcessor();
            sonic.setSpeed(clip.speed);
            audioProcessors.add(sonic);
        }
        return new Effects(audioProcessors, videoEffects);
    }
}
