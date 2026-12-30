package com.mendl.provideoeditor;

import androidx.annotation.NonNull;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.RgbMatrix;

@UnstableApi
public final class FilterPreset {

    public static final String[] NAMES = {
        "Original", "Vivid", "Warm", "Cool", "Vintage",
        "Sepia", "B&W", "Noir", "Fade", "Cinema",
        "Golden", "TealOrg", "Cyber", "Pastel", "Sunset",
        "Matrix", "Moody", "Invert"
    };

    private FilterPreset() {}

    public static RgbMatrix getMatrix(@NonNull String name) {
        switch (name) {
            case "Vivid":
                return (t, hdr) -> new float[]{
                    1.24f, -0.07f, -0.07f, 0f,
                    -0.07f, 1.24f, -0.07f, 0f,
                    -0.07f, -0.07f, 1.24f, 0f,
                    0f, 0f, 0f, 1f
                };
            case "Warm":
                return (t, hdr) -> new float[]{
                    1.15f, 0.05f, 0f, 0f,
                    0f, 1.03f, 0f, 0f,
                    0f, -0.05f, 0.85f, 0f,
                    0f, 0f, 0f, 1f
                };
            case "Cool":
                return (t, hdr) -> new float[]{
                    0.88f, 0f, 0f, 0f,
                    0f, 1.0f, 0.04f, 0f,
                    0f, 0.05f, 1.18f, 0f,
                    0f, 0f, 0f, 1f
                };
            case "Vintage":
                return (t, hdr) -> new float[]{
                    0.95f, 0.15f, 0.05f, 0f,
                    0.05f, 0.90f, 0.08f, 0f,
                    0.02f, 0.12f, 0.72f, 0f,
                    0f, 0f, 0f, 1f
                };
            case "Sepia":
                return (t, hdr) -> new float[]{
                    0.393f, 0.349f, 0.272f, 0f,
                    0.769f, 0.686f, 0.534f, 0f,
                    0.189f, 0.168f, 0.131f, 0f,
                    0f, 0f, 0f, 1f
                };
            case "B&W":
                return (t, hdr) -> new float[]{
                    0.299f, 0.299f, 0.299f, 0f,
                    0.587f, 0.587f, 0.587f, 0f,
                    0.114f, 0.114f, 0.114f, 0f,
                    0f, 0f, 0f, 1f
                };
            case "Noir":
                return (t, hdr) -> new float[]{
                    0.42f, 0.42f, 0.42f, 0f,
                    0.80f, 0.80f, 0.80f, 0f,
                    0.16f, 0.16f, 0.16f, 0f,
                    -0.12f, -0.12f, -0.12f, 1f
                };
            case "Fade":
                return (t, hdr) -> new float[]{
                    0.82f, 0.04f, 0.04f, 0f,
                    0.04f, 0.82f, 0.04f, 0f,
                    0.04f, 0.04f, 0.82f, 0f,
                    0.08f, 0.08f, 0.09f, 1f
                };
            case "Cinema":
                return (t, hdr) -> new float[]{
                    1.08f, -0.02f, -0.04f, 0f,
                    0.02f, 1.02f, 0.04f, 0f,
                    -0.06f, 0.08f, 1.12f, 0f,
                    0f, 0f, 0f, 1f
                };
            case "Golden":
                return (t, hdr) -> new float[]{
                    1.22f, 0.08f, 0f, 0f,
                    0.04f, 1.08f, -0.04f, 0f,
                    -0.04f, -0.06f, 0.72f, 0f,
                    0.04f, 0.02f, -0.02f, 1f
                };
            case "TealOrg":
                return (t, hdr) -> new float[]{
                    1.18f, 0.08f, -0.10f, 0f,
                    -0.04f, 1.02f, 0.06f, 0f,
                    -0.12f, 0.14f, 1.16f, 0f,
                    0f, 0f, 0f, 1f
                };
            case "Cyber":
                return (t, hdr) -> new float[]{
                    1.25f, -0.15f, 0.25f, 0f,
                    -0.10f, 0.90f, 0.15f, 0f,
                    0.20f, 0.05f, 1.35f, 0f,
                    0f, 0f, 0f, 1f
                };
            case "Pastel":
                return (t, hdr) -> new float[]{
                    0.85f, 0.10f, 0.05f, 0f,
                    0.06f, 0.86f, 0.08f, 0f,
                    0.05f, 0.08f, 0.88f, 0f,
                    0.10f, 0.09f, 0.11f, 1f
                };
            case "Sunset":
                return (t, hdr) -> new float[]{
                    1.28f, 0.06f, 0.02f, 0f,
                    0.08f, 0.88f, 0.02f, 0f,
                    0.02f, -0.04f, 0.78f, 0f,
                    0.05f, 0f, 0.02f, 1f
                };
            case "Matrix":
                return (t, hdr) -> new float[]{
                    0.45f, 0.10f, 0.05f, 0f,
                    0.15f, 1.25f, 0.15f, 0f,
                    0.05f, 0.15f, 0.45f, 0f,
                    -0.05f, 0.02f, -0.05f, 1f
                };
            case "Moody":
                return (t, hdr) -> new float[]{
                    0.88f, 0.04f, 0.02f, 0f,
                    0.02f, 0.86f, 0.04f, 0f,
                    0.02f, 0.04f, 0.94f, 0f,
                    -0.06f, -0.06f, -0.04f, 1f
                };
            case "Invert":
                return (t, hdr) -> new float[]{
                    -1f, 0f, 0f, 0f,
                    0f, -1f, 0f, 0f,
                    0f, 0f, -1f, 0f,
                    1f, 1f, 1f, 1f
                };
            default:
                return null;
        }
    }
}
