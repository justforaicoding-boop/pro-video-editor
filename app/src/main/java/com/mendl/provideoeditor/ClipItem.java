package com.mendl.provideoeditor;

import android.graphics.Color;
import android.net.Uri;
import java.util.UUID;

public class ClipItem {
    public final String id;
    public Uri uri;
    public String displayName;
    public long sourceDurationMs;
    public long trimStartMs;
    public long trimEndMs;
    public boolean isImage = false;

    // Speed
    public float speed = 1.0f;

    // Filter & Adjustments
    public String filterName = "Original";
    public float brightness = 0f;   // -100 to 100
    public float contrast = 0f;     // -100 to 100
    public float saturation = 0f;   // -100 to 100

    // Pro FX
    public String fxName = "None";
    public float fxIntensity = 0.65f; // 0.0 to 1.0

    // Motion / Pan & Zoom (Ken Burns)
    public String motionName = "None";
    public float motionAmount = 0.35f; // 0.05 to 1.0

    // Fade In / Out
    public float fadeInSec = 0f;   // 0.0 to 5.0
    public float fadeOutSec = 0f;  // 0.0 to 5.0
    public int fadeColor = Color.BLACK;

    // Transform
    public int rotationDeg = 0;     // 0, 90, 180, 270
    public boolean flipH = false;
    public boolean flipV = false;

    // Audio
    public boolean muted = false;
    public float volume = 1.0f;     // 0 to 1

    // Chroma Key (Green Screen)
    public boolean chromaEnabled = false;
    public int chromaMode = 0;              // 0 = Green, 1 = Blue
    public float chromaSensitivity = 0.42f; // 0.1 to 0.9
    public float chromaSmoothness = 0.12f;  // 0.01 to 0.4
    public int chromaBgColor = Color.parseColor("#FF141B2D");
    public Uri chromaBgImageUri = null;

    // Text Overlay
    public String textOverlay = "";
    public int textColor = Color.WHITE;
    public float textSizeSp = 24f;
    public int textPosition = 2; // 0 = Top, 1 = Center, 2 = Bottom

    public ClipItem(Uri uri, String displayName, long sourceDurationMs) {
        this.id = UUID.randomUUID().toString();
        this.uri = uri;
        this.displayName = displayName != null ? displayName : "Clip";
        this.sourceDurationMs = Math.max(500L, sourceDurationMs);
        this.trimStartMs = 0L;
        this.trimEndMs = this.sourceDurationMs;
    }

    private ClipItem(ClipItem src, boolean newId) {
        this.id = newId ? UUID.randomUUID().toString() : src.id;
        this.uri = src.uri;
        this.displayName = src.displayName;
        this.sourceDurationMs = src.sourceDurationMs;
        this.trimStartMs = src.trimStartMs;
        this.trimEndMs = src.trimEndMs;
        this.isImage = src.isImage;
        this.speed = src.speed;
        this.filterName = src.filterName;
        this.brightness = src.brightness;
        this.contrast = src.contrast;
        this.saturation = src.saturation;
        this.fxName = src.fxName;
        this.fxIntensity = src.fxIntensity;
        this.motionName = src.motionName;
        this.motionAmount = src.motionAmount;
        this.fadeInSec = src.fadeInSec;
        this.fadeOutSec = src.fadeOutSec;
        this.fadeColor = src.fadeColor;
        this.rotationDeg = src.rotationDeg;
        this.flipH = src.flipH;
        this.flipV = src.flipV;
        this.muted = src.muted;
        this.volume = src.volume;
        this.chromaEnabled = src.chromaEnabled;
        this.chromaMode = src.chromaMode;
        this.chromaSensitivity = src.chromaSensitivity;
        this.chromaSmoothness = src.chromaSmoothness;
        this.chromaBgColor = src.chromaBgColor;
        this.chromaBgImageUri = src.chromaBgImageUri;
        this.textOverlay = src.textOverlay;
        this.textColor = src.textColor;
        this.textSizeSp = src.textSizeSp;
        this.textPosition = src.textPosition;
    }

    public ClipItem copy() {
        return new ClipItem(this, false);
    }

    public ClipItem duplicate() {
        return new ClipItem(this, true);
    }

    public long getTrimmedDurationMs() {
        return Math.max(200L, trimEndMs - trimStartMs);
    }

    public long getOutputDurationMs() {
        return Math.max(200L, (long) (getTrimmedDurationMs() / Math.max(0.25f, speed)));
    }

    public boolean hasProFx() {
        return (fxName != null && !"None".equals(fxName))
                || (motionName != null && !"None".equals(motionName))
                || fadeInSec > 0.02f
                || fadeOutSec > 0.02f;
    }
}
