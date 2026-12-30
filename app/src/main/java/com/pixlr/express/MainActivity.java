package com.pixlr.express;

import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.DebugTraceUtil;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.common.collect.ImmutableList;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

@UnstableApi
public class MainActivity extends AppCompatActivity {

    private static final int MAX_UNDO = 25;

    private final List<ClipItem> clips = new ArrayList<>();
    private final Deque<List<ClipItem>> undoStack = new ArrayDeque<>();
    private final Deque<List<ClipItem>> redoStack = new ArrayDeque<>();

    private int selectedIndex = 0;
    private float projectAspectRatio = 0f; // 0 = Original
    private String projectAspectLabel = "Original";
    @Nullable
    private Uri bgMusicUri = null;
    private String bgMusicName = "";
    private String activeTool = "FX";

    private ExoPlayer player;
    private PlayerView playerView;
    private TimelineAdapter timelineAdapter;

    private TextView btnUndo, btnRedo, btnExport;
    private TextView tvLiveOverlay, tvStatusBadge;
    private LinearLayout emptyState, musicStrip, toolDock;
    private TextView tvTimeCurrent, btnSkipBack, btnPlayPause, btnSkipFwd, tvTimeTotal;
    private TextView btnAddClip, tvMusicName, btnClearMusic;
    private SeekBar seekTimeline;
    private FrameLayout panelContainer;
    private RecyclerView rvTimeline;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean userSeeking = false;

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            if (player != null && !userSeeking && !clips.isEmpty()) {
                long pos = Math.max(0L, player.getCurrentPosition());
                long dur = Math.max(1L, player.getDuration() > 0 ? player.getDuration() : getSelectedClip().getTrimmedDurationMs());
                tvTimeCurrent.setText(TimelineAdapter.formatShort(pos));
                tvTimeTotal.setText(TimelineAdapter.formatShort(dur));
                seekTimeline.setMax((int) dur);
                seekTimeline.setProgress((int) Math.min(pos, dur));
            }
            handler.postDelayed(this, 100L);
        }
    };

    private ActivityResultLauncher<Intent> pickMediaLauncher;
    private ActivityResultLauncher<Intent> pickAudioLauncher;
    private ActivityResultLauncher<Intent> pickBgImageLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        registerLaunchers();
        initPlayer();
        initTimeline();
        initToolDock();
        wireControls();
        updateUiState();
        handler.post(progressTicker);
    }

    private void bindViews() {
        btnUndo = findViewById(R.id.btnUndo);
        btnRedo = findViewById(R.id.btnRedo);
        btnExport = findViewById(R.id.btnExport);
        playerView = findViewById(R.id.playerView);
        tvLiveOverlay = findViewById(R.id.tvLiveOverlay);
        emptyState = findViewById(R.id.emptyState);
        tvStatusBadge = findViewById(R.id.tvStatusBadge);
        tvTimeCurrent = findViewById(R.id.tvTimeCurrent);
        btnSkipBack = findViewById(R.id.btnSkipBack);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnSkipFwd = findViewById(R.id.btnSkipFwd);
        tvTimeTotal = findViewById(R.id.tvTimeTotal);
        seekTimeline = findViewById(R.id.seekTimeline);
        rvTimeline = findViewById(R.id.rvTimeline);
        btnAddClip = findViewById(R.id.btnAddClip);
        musicStrip = findViewById(R.id.musicStrip);
        tvMusicName = findViewById(R.id.tvMusicName);
        btnClearMusic = findViewById(R.id.btnClearMusic);
        panelContainer = findViewById(R.id.panelContainer);
        toolDock = findViewById(R.id.toolDock);

        Button btnImportEmpty = findViewById(R.id.btnImportEmpty);
        btnImportEmpty.setOnClickListener(v -> launchMediaPicker());
    }

    private void registerLaunchers() {
        pickMediaLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                    Intent data = result.getData();
                    List<Uri> uris = new ArrayList<>();
                    if (data.getClipData() != null) {
                        int count = data.getClipData().getItemCount();
                        for (int i = 0; i < count; i++) {
                            uris.add(data.getClipData().getItemAt(i).getUri());
                        }
                    } else if (data.getData() != null) {
                        uris.add(data.getData());
                    }
                    if (!uris.isEmpty()) {
                        saveUndoSnapshot();
                        for (Uri u : uris) {
                            tryTakePersistable(u);
                            addMediaUri(u);
                        }
                        selectedIndex = clips.size() - 1;
                        updateUiState();
                        loadSelectedClipIntoPlayer();
                        renderActivePanel();
                    }
                });

        pickAudioLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                    Uri uri = result.getData().getData();
                    if (uri != null) {
                        tryTakePersistable(uri);
                        bgMusicUri = uri;
                        bgMusicName = getDisplayName(uri, "music.mp3");
                        updateUiState();
                        showStatus("Music added: " + bgMusicName);
                    }
                });

        pickBgImageLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                    Uri uri = result.getData().getData();
                    ClipItem clip = getSelectedClip();
                    if (uri != null && clip != null) {
                        saveUndoSnapshot();
                        tryTakePersistable(uri);
                        clip.chromaBgImageUri = uri;
                        clip.chromaEnabled = true;
                        applyPreviewEffects();
                        timelineAdapter.submitData(clips, selectedIndex);
                        renderActivePanel();
                        showStatus("Green screen background set");
                    }
                });
    }

    private void tryTakePersistable(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {}
    }

    private void launchMediaPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "image/*"});
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        pickMediaLauncher.launch(intent);
    }

    private void launchAudioPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        pickAudioLauncher.launch(intent);
    }

    private void launchBgImagePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        pickBgImageLauncher.launch(intent);
    }

    private void addMediaUri(Uri uri) {
        ContentResolver cr = getContentResolver();
        String mime = cr.getType(uri);
        boolean isImg = mime != null && mime.startsWith("image/");
        String name = getDisplayName(uri, isImg ? "Photo" : "Video");
        long durationMs = isImg ? 4000L : getVideoDurationMs(uri);
        ClipItem item = new ClipItem(uri, name, durationMs);
        item.isImage = isImg;
        clips.add(item);
    }

    private long getVideoDurationMs(Uri uri) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(this, uri);
            String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null) return Math.max(500L, Long.parseLong(d));
        } catch (Exception ignored) {
        } finally {
            try { mmr.release(); } catch (Exception ignored) {}
        }
        return 5000L;
    }

    private String getDisplayName(Uri uri, String fallback) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String n = c.getString(idx);
                    if (n != null && !n.trim().isEmpty()) return n;
                }
            }
        } catch (Exception ignored) {}
        return fallback;
    }

    private void initPlayer() {
        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);
        playerView.setUseController(false);
        player.setRepeatMode(Player.REPEAT_MODE_ONE);
        player.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                btnPlayPause.setText(isPlaying ? "⏸" : "▶");
            }
        });
    }

    private void initTimeline() {
        rvTimeline.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        timelineAdapter = new TimelineAdapter(position -> {
            if (position >= 0 && position < clips.size()) {
                selectedIndex = position;
                timelineAdapter.setSelectedIndex(selectedIndex);
                loadSelectedClipIntoPlayer();
                renderActivePanel();
            }
        });
        rvTimeline.setAdapter(timelineAdapter);
    }

    private void initToolDock() {
        String[] tools = {
            "FX", "Motion", "Fade", "Filters", "Adjust",
            "Green", "Trim", "Split", "Speed", "Text",
            "Rotate", "Ratio", "Audio", "Clip"
        };
        toolDock.removeAllViews();
        for (String t : tools) {
            TextView tv = new TextView(this);
            tv.setText(t);
            tv.setTextSize(12f);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(14), dp(8), dp(14), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            tv.setLayoutParams(lp);
            tv.setTag(t);
            tv.setOnClickListener(v -> {
                activeTool = t;
                refreshToolDockStyles();
                renderActivePanel();
            });
            toolDock.addView(tv);
        }
        refreshToolDockStyles();
    }

    private void refreshToolDockStyles() {
        for (int i = 0; i < toolDock.getChildCount(); i++) {
            View child = toolDock.getChildAt(i);
            if (child instanceof TextView) {
                TextView tv = (TextView) child;
                boolean active = activeTool.equals(tv.getTag());
                tv.setBackgroundResource(active ? R.drawable.bg_pill_accent : R.drawable.bg_tool_btn);
                tv.setTextColor(Color.WHITE);
            }
        }
    }

    private void wireControls() {
        btnAddClip.setOnClickListener(v -> launchMediaPicker());
        btnUndo.setOnClickListener(v -> performUndo());
        btnRedo.setOnClickListener(v -> performRedo());
        btnExport.setOnClickListener(v -> startExport());

        btnPlayPause.setOnClickListener(v -> {
            if (clips.isEmpty()) return;
            if (player.isPlaying()) player.pause();
            else player.play();
        });
        btnSkipBack.setOnClickListener(v -> {
            if (player != null) player.seekTo(Math.max(0L, player.getCurrentPosition() - 2000L));
        });
        btnSkipFwd.setOnClickListener(v -> {
            if (player != null) {
                long target = player.getCurrentPosition() + 2000L;
                player.seekTo(Math.min(Math.max(0L, player.getDuration()), target));
            }
        });
        btnClearMusic.setOnClickListener(v -> {
            bgMusicUri = null;
            bgMusicName = "";
            updateUiState();
            showStatus("Background music removed");
        });

        seekTimeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && player != null) {
                    tvTimeCurrent.setText(TimelineAdapter.formatShort(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                userSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                userSeeking = false;
                if (player != null) player.seekTo(seekBar.getProgress());
            }
        });
    }

    @Nullable
    private ClipItem getSelectedClip() {
        if (clips.isEmpty()) return null;
        if (selectedIndex < 0) selectedIndex = 0;
        if (selectedIndex >= clips.size()) selectedIndex = clips.size() - 1;
        return clips.get(selectedIndex);
    }

    private void updateUiState() {
        boolean hasClips = !clips.isEmpty();
        emptyState.setVisibility(hasClips ? View.GONE : View.VISIBLE);
        playerView.setVisibility(hasClips ? View.VISIBLE : View.INVISIBLE);
        btnExport.setAlpha(hasClips ? 1.0f : 0.45f);
        btnExport.setEnabled(hasClips);
        btnUndo.setAlpha(undoStack.isEmpty() ? 0.4f : 1.0f);
        btnRedo.setAlpha(redoStack.isEmpty() ? 0.4f : 1.0f);
        musicStrip.setVisibility(bgMusicUri != null ? View.VISIBLE : View.GONE);
        if (bgMusicUri != null) {
            tvMusicName.setText("🎵 " + bgMusicName);
        }
        timelineAdapter.submitData(clips, selectedIndex);
        updateLiveOverlayText();
    }

    private void loadSelectedClipIntoPlayer() {
        ClipItem clip = getSelectedClip();
        if (clip == null || player == null) {
            if (player != null) player.clearMediaItems();
            return;
        }
        MediaItem.Builder mb = new MediaItem.Builder().setUri(clip.uri);
        if (clip.isImage) {
            mb.setImageDurationMs(clip.getTrimmedDurationMs());
        } else {
            mb.setClippingConfiguration(
                    new MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clip.trimStartMs)
                            .setEndPositionMs(clip.trimEndMs)
                            .build()
            );
        }
        player.setMediaItem(mb.build());
        player.setPlaybackSpeed(clip.speed);
        player.setVolume(clip.muted ? 0f : clip.volume);
        applyPreviewEffects();
        player.prepare();
        player.play();
        updateLiveOverlayText();
    }

    private void applyPreviewEffects() {
        ClipItem clip = getSelectedClip();
        if (clip == null || player == null) return;
        try {
            List<Effect> fx = EffectBuilder.buildVideoEffects(clip, projectAspectRatio, false);
            player.setVideoEffects(fx);
        } catch (Exception e) {
            showStatus("Preview FX error");
        }
        player.setPlaybackSpeed(clip.speed);
        player.setVolume(clip.muted ? 0f : clip.volume);
        updateLiveOverlayText();
    }

    private void updateLiveOverlayText() {
        ClipItem clip = getSelectedClip();
        if (clip == null || clip.textOverlay == null || clip.textOverlay.trim().isEmpty()) {
            tvLiveOverlay.setVisibility(View.GONE);
            return;
        }
        tvLiveOverlay.setVisibility(View.VISIBLE);
        tvLiveOverlay.setText(clip.textOverlay.trim());
        tvLiveOverlay.setTextColor(clip.textColor);
        tvLiveOverlay.setTextSize(clip.textSizeSp);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) tvLiveOverlay.getLayoutParams();
        if (clip.textPosition == 0) lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        else if (clip.textPosition == 1) lp.gravity = Gravity.CENTER;
        else lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        tvLiveOverlay.setLayoutParams(lp);
    }

    private void saveUndoSnapshot() {
        List<ClipItem> snap = new ArrayList<>();
        for (ClipItem c : clips) snap.add(c.copy());
        undoStack.push(snap);
        while (undoStack.size() > MAX_UNDO) undoStack.removeLast();
        redoStack.clear();
        btnUndo.setAlpha(1.0f);
        btnRedo.setAlpha(0.4f);
    }

    private void performUndo() {
        if (undoStack.isEmpty()) return;
        List<ClipItem> cur = new ArrayList<>();
        for (ClipItem c : clips) cur.add(c.copy());
        redoStack.push(cur);
        clips.clear();
        clips.addAll(undoStack.pop());
        if (selectedIndex >= clips.size()) selectedIndex = Math.max(0, clips.size() - 1);
        updateUiState();
        loadSelectedClipIntoPlayer();
        renderActivePanel();
        showStatus("Undone");
    }

    private void performRedo() {
        if (redoStack.isEmpty()) return;
        List<ClipItem> cur = new ArrayList<>();
        for (ClipItem c : clips) cur.add(c.copy());
        undoStack.push(cur);
        clips.clear();
        clips.addAll(redoStack.pop());
        if (selectedIndex >= clips.size()) selectedIndex = Math.max(0, clips.size() - 1);
        updateUiState();
        loadSelectedClipIntoPlayer();
        renderActivePanel();
        showStatus("Redone");
    }

    private void showStatus(String msg) {
        tvStatusBadge.setText(msg);
        tvStatusBadge.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideStatusRunnable);
        handler.postDelayed(hideStatusRunnable, 2000L);
    }

    private final Runnable hideStatusRunnable = () -> tvStatusBadge.setVisibility(View.GONE);

    private void renderActivePanel() {
        panelContainer.removeAllViews();
        ClipItem clip = getSelectedClip();
        if (clip == null) {
            TextView tv = makeLabel("Tap + Add to import videos or photos", 13f, Color.parseColor("#FF9EA4B8"));
            tv.setGravity(Gravity.CENTER);
            panelContainer.addView(tv);
            return;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(8), dp(12), dp(8));

        switch (activeTool) {
            case "FX":
                buildFxPanel(box, clip);
                break;
            case "Motion":
                buildMotionPanel(box, clip);
                break;
            case "Fade":
                buildFadePanel(box, clip);
                break;
            case "Filters":
                buildFiltersPanel(box, clip);
                break;
            case "Adjust":
                buildAdjustPanel(box, clip);
                break;
            case "Green":
                buildGreenScreenPanel(box, clip);
                break;
            case "Trim":
                buildTrimPanel(box, clip);
                break;
            case "Split":
                buildSplitPanel(box, clip);
                break;
            case "Speed":
                buildSpeedPanel(box, clip);
                break;
            case "Text":
                buildTextPanel(box, clip);
                break;
            case "Rotate":
                buildRotatePanel(box, clip);
                break;
            case "Ratio":
                buildRatioPanel(box);
                break;
            case "Audio":
                buildAudioPanel(box, clip);
                break;
            case "Clip":
                buildClipManagePanel(box, clip);
                break;
        }

        panelContainer.addView(box);
    }

    private void buildFxPanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Pro FX (20 real GLSL effects)", 12f, Color.parseColor("#FF00D2D3")));
        box.addView(makeChipRow(ProFxEffect.FX_NAMES, clip.fxName, chosen -> {
            saveUndoSnapshot();
            clip.fxName = chosen;
            applyPreviewEffects();
            timelineAdapter.submitData(clips, selectedIndex);
            renderActivePanel();
        }));
        box.addView(makeSliderRow("Intensity", 0, 100, (int) (clip.fxIntensity * 100), val -> {
            clip.fxIntensity = val / 100f;
            applyPreviewEffects();
        }));
    }

    private void buildMotionPanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Motion / Pan & Zoom (Ken Burns)", 12f, Color.parseColor("#FF00D2D3")));
        box.addView(makeChipRow(ProFxEffect.MOTION_NAMES, clip.motionName, chosen -> {
            saveUndoSnapshot();
            clip.motionName = chosen;
            applyPreviewEffects();
            timelineAdapter.submitData(clips, selectedIndex);
            renderActivePanel();
        }));
        box.addView(makeSliderRow("Amount", 5, 100, (int) (clip.motionAmount * 100), val -> {
            clip.motionAmount = val / 100f;
            applyPreviewEffects();
        }));
    }

    private void buildFadePanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Fade In / Fade Out", 12f, Color.parseColor("#FF00D2D3")));
        box.addView(makeSliderRow("Fade In (x0.1s)", 0, 50, (int) (clip.fadeInSec * 10), val -> {
            clip.fadeInSec = val / 10f;
            applyPreviewEffects();
            timelineAdapter.submitData(clips, selectedIndex);
        }));
        box.addView(makeSliderRow("Fade Out (x0.1s)", 0, 50, (int) (clip.fadeOutSec * 10), val -> {
            clip.fadeOutSec = val / 10f;
            applyPreviewEffects();
            timelineAdapter.submitData(clips, selectedIndex);
        }));
        String[] colors = {"Black", "White"};
        String cur = clip.fadeColor == Color.WHITE ? "White" : "Black";
        box.addView(makeChipRow(colors, cur, chosen -> {
            saveUndoSnapshot();
            clip.fadeColor = "White".equals(chosen) ? Color.WHITE : Color.BLACK;
            applyPreviewEffects();
            renderActivePanel();
        }));
    }

    private void buildFiltersPanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Color Filters (18 Presets)", 12f, Color.parseColor("#FF00D2D3")));
        box.addView(makeChipRow(FilterPreset.NAMES, clip.filterName, chosen -> {
            saveUndoSnapshot();
            clip.filterName = chosen;
            applyPreviewEffects();
            timelineAdapter.submitData(clips, selectedIndex);
            renderActivePanel();
        }));
    }

    private void buildAdjustPanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Color Adjustments", 12f, Color.parseColor("#FF00D2D3")));
        box.addView(makeSliderRow("Brightness", -100, 100, (int) clip.brightness, val -> {
            clip.brightness = val;
            applyPreviewEffects();
        }));
        box.addView(makeSliderRow("Contrast", -100, 100, (int) clip.contrast, val -> {
            clip.contrast = val;
            applyPreviewEffects();
        }));
        box.addView(makeSliderRow("Saturation", -100, 100, (int) clip.saturation, val -> {
            clip.saturation = val;
            applyPreviewEffects();
        }));
    }

    private void buildGreenScreenPanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Green / Blue Screen (Chroma Key)", 12f, Color.parseColor("#FF2ED573")));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(makeButton(clip.chromaEnabled ? "ON" : "OFF", clip.chromaEnabled, v -> {
            saveUndoSnapshot();
            clip.chromaEnabled = !clip.chromaEnabled;
            applyPreviewEffects();
            timelineAdapter.submitData(clips, selectedIndex);
            renderActivePanel();
        }));
        row.addView(makeButton(clip.chromaMode == 0 ? "Green Key" : "Blue Key", false, v -> {
            saveUndoSnapshot();
            clip.chromaMode = clip.chromaMode == 0 ? 1 : 0;
            applyPreviewEffects();
            renderActivePanel();
        }));
        row.addView(makeButton("BG Photo", clip.chromaBgImageUri != null, v -> launchBgImagePicker()));
        if (clip.chromaBgImageUri != null) {
            row.addView(makeButton("Clear BG", false, v -> {
                saveUndoSnapshot();
                clip.chromaBgImageUri = null;
                applyPreviewEffects();
                renderActivePanel();
            }));
        }
        box.addView(wrapHScroll(row));
        box.addView(makeSliderRow("Sensitivity", 10, 90, (int) (clip.chromaSensitivity * 100), val -> {
            clip.chromaSensitivity = val / 100f;
            applyPreviewEffects();
        }));
        box.addView(makeSliderRow("Smoothness", 1, 40, (int) (clip.chromaSmoothness * 100), val -> {
            clip.chromaSmoothness = val / 100f;
            applyPreviewEffects();
        }));
    }

    private void buildTrimPanel(LinearLayout box, ClipItem clip) {
        if (clip.isImage) {
            box.addView(makeLabel("Photo Duration: " + (clip.trimEndMs / 1000f) + "s", 12f, Color.parseColor("#FF00D2D3")));
            box.addView(makeSliderRow("Seconds", 1, 30, (int) Math.max(1, clip.trimEndMs / 1000L), val -> {
                clip.sourceDurationMs = val * 1000L;
                clip.trimStartMs = 0L;
                clip.trimEndMs = val * 1000L;
                loadSelectedClipIntoPlayer();
                timelineAdapter.submitData(clips, selectedIndex);
            }));
        } else {
            int maxSec = (int) Math.max(1, clip.sourceDurationMs / 1000L);
            box.addView(makeLabel("Trim: " + TimelineAdapter.formatShort(clip.trimStartMs) + " to " + TimelineAdapter.formatShort(clip.trimEndMs), 12f, Color.parseColor("#FF00D2D3")));
            box.addView(makeSliderRow("Start (s)", 0, maxSec - 1, (int) (clip.trimStartMs / 1000L), val -> {
                clip.trimStartMs = Math.min(val * 1000L, clip.trimEndMs - 500L);
                loadSelectedClipIntoPlayer();
                timelineAdapter.submitData(clips, selectedIndex);
            }));
            box.addView(makeSliderRow("End (s)", 1, maxSec, (int) (clip.trimEndMs / 1000L), val -> {
                clip.trimEndMs = Math.max(val * 1000L, clip.trimStartMs + 500L);
                loadSelectedClipIntoPlayer();
                timelineAdapter.submitData(clips, selectedIndex);
            }));
        }
    }

    private void buildSplitPanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Split Clip at Playhead", 12f, Color.parseColor("#FF00D2D3")));
        box.addView(makeButton("Split Now", true, v -> {
            if (clip.isImage) {
                showStatus("Use Duplicate for photos");
                return;
            }
            long pos = player != null ? player.getCurrentPosition() : 0L;
            long absPos = clip.trimStartMs + pos;
            if (absPos <= clip.trimStartMs + 300L || absPos >= clip.trimEndMs - 300L) {
                showStatus("Move playhead inside the clip");
                return;
            }
            saveUndoSnapshot();
            ClipItem right = clip.duplicate();
            right.trimStartMs = absPos;
            clip.trimEndMs = absPos;
            clips.add(selectedIndex + 1, right);
            updateUiState();
            loadSelectedClipIntoPlayer();
            showStatus("Clip split");
        }));
    }

    private void buildSpeedPanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel(String.format(Locale.US, "Speed: %.2fx", clip.speed), 12f, Color.parseColor("#FF00D2D3")));
        String[] presets = {"0.25x", "0.5x", "0.75x", "1.0x", "1.5x", "2.0x", "3.0x", "4.0x"};
        String cur = String.format(Locale.US, "%.1fx", clip.speed);
        if (Math.abs(clip.speed - 0.25f) < 0.01f) cur = "0.25x";
        if (Math.abs(clip.speed - 0.75f) < 0.01f) cur = "0.75x";
        box.addView(makeChipRow(presets, cur, chosen -> {
            saveUndoSnapshot();
            clip.speed = Float.parseFloat(chosen.replace("x", ""));
            applyPreviewEffects();
            timelineAdapter.submitData(clips, selectedIndex);
            renderActivePanel();
        }));
    }

    private void buildTextPanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Text Overlay", 12f, Color.parseColor("#FF00D2D3")));
        EditText et = new EditText(this);
        et.setHint("Type overlay text...");
        et.setHintTextColor(Color.parseColor("#FF63697A"));
        et.setTextColor(Color.WHITE);
        et.setBackgroundResource(R.drawable.bg_tool_btn);
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        et.setText(clip.textOverlay);
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                clip.textOverlay = s.toString();
                updateLiveOverlayText();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        box.addView(et);
        String[] pos = {"Top", "Center", "Bottom"};
        box.addView(makeChipRow(pos, pos[Math.max(0, Math.min(2, clip.textPosition))], chosen -> {
            if ("Top".equals(chosen)) clip.textPosition = 0;
            else if ("Center".equals(chosen)) clip.textPosition = 1;
            else clip.textPosition = 2;
            updateLiveOverlayText();
            renderActivePanel();
        }));
    }

    private void buildRotatePanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Transform", 12f, Color.parseColor("#FF00D2D3")));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(makeButton("Rotate 90°", false, v -> {
            saveUndoSnapshot();
            clip.rotationDeg = (clip.rotationDeg + 90) % 360;
            applyPreviewEffects();
        }));
        row.addView(makeButton("Flip H", clip.flipH, v -> {
            saveUndoSnapshot();
            clip.flipH = !clip.flipH;
            applyPreviewEffects();
            renderActivePanel();
        }));
        row.addView(makeButton("Flip V", clip.flipV, v -> {
            saveUndoSnapshot();
            clip.flipV = !clip.flipV;
            applyPreviewEffects();
            renderActivePanel();
        }));
        box.addView(wrapHScroll(row));
    }

    private void buildRatioPanel(LinearLayout box) {
        box.addView(makeLabel("Aspect Ratio", 12f, Color.parseColor("#FF00D2D3")));
        String[] ratios = {"Original", "16:9", "9:16", "1:1", "4:5"};
        box.addView(makeChipRow(ratios, projectAspectLabel, chosen -> {
            projectAspectLabel = chosen;
            switch (chosen) {
                case "16:9": projectAspectRatio = 16f / 9f; break;
                case "9:16": projectAspectRatio = 9f / 16f; break;
                case "1:1": projectAspectRatio = 1f; break;
                case "4:5": projectAspectRatio = 4f / 5f; break;
                default: projectAspectRatio = 0f; break;
            }
            applyPreviewEffects();
            renderActivePanel();
        }));
    }

    private void buildAudioPanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Audio & Music", 12f, Color.parseColor("#FF00D2D3")));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(makeButton(clip.muted ? "Unmute" : "Mute Clip", clip.muted, v -> {
            saveUndoSnapshot();
            clip.muted = !clip.muted;
            applyPreviewEffects();
            timelineAdapter.submitData(clips, selectedIndex);
            renderActivePanel();
        }));
        row.addView(makeButton("Add Music", bgMusicUri != null, v -> launchAudioPicker()));
        box.addView(wrapHScroll(row));
        box.addView(makeSliderRow("Volume", 0, 100, (int) (clip.volume * 100), val -> {
            clip.volume = val / 100f;
            applyPreviewEffects();
        }));
    }

    private void buildClipManagePanel(LinearLayout box, ClipItem clip) {
        box.addView(makeLabel("Manage Clip #" + (selectedIndex + 1), 12f, Color.parseColor("#FF00D2D3")));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(makeButton("Move L", false, v -> {
            if (selectedIndex > 0) {
                saveUndoSnapshot();
                ClipItem cur = clips.remove(selectedIndex);
                selectedIndex--;
                clips.add(selectedIndex, cur);
                updateUiState();
                renderActivePanel();
            }
        }));
        row.addView(makeButton("Move R", false, v -> {
            if (selectedIndex < clips.size() - 1) {
                saveUndoSnapshot();
                ClipItem cur = clips.remove(selectedIndex);
                selectedIndex++;
                clips.add(selectedIndex, cur);
                updateUiState();
                renderActivePanel();
            }
        }));
        row.addView(makeButton("Duplicate", false, v -> {
            saveUndoSnapshot();
            clips.add(selectedIndex + 1, clip.duplicate());
            selectedIndex++;
            updateUiState();
            loadSelectedClipIntoPlayer();
        }));
        row.addView(makeButton("Delete", false, v -> {
            saveUndoSnapshot();
            clips.remove(selectedIndex);
            if (selectedIndex >= clips.size()) selectedIndex = Math.max(0, clips.size() - 1);
            updateUiState();
            loadSelectedClipIntoPlayer();
            renderActivePanel();
        }));
        box.addView(wrapHScroll(row));
    }

    private void startExport() {
        if (clips.isEmpty()) {
            showStatus("Add a video or photo first");
            return;
        }
        if (player != null) player.pause();

        File outDir = new File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Exports");
        if (!outDir.exists()) outDir.mkdirs();
        File outFile = new File(outDir, "edit_" + System.currentTimeMillis() + ".mp4");

        LinearLayout dlgLayout = new LinearLayout(this);
        dlgLayout.setOrientation(LinearLayout.VERTICAL);
        dlgLayout.setPadding(dp(20), dp(14), dp(20), dp(8));
        TextView tvPct = new TextView(this);
        tvPct.setText("Preparing...");
        tvPct.setTextSize(14f);
        dlgLayout.addView(tvPct);
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setPadding(0, dp(10), 0, dp(4));
        dlgLayout.addView(pb);

        final Transformer[] transformerRef = new Transformer[1];
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Exporting MP4...")
                .setView(dlgLayout)
                .setCancelable(false)
                .setNegativeButton("Cancel", (d, w) -> {
                    if (transformerRef[0] != null) {
                        transformerRef[0].cancel();
                    }
                })
                .create();
        dialog.show();

        List<EditedMediaItem> items = new ArrayList<>();
        for (ClipItem c : clips) {
            MediaItem.Builder mb = new MediaItem.Builder().setUri(c.uri);
            if (c.isImage) {
                mb.setImageDurationMs(c.getTrimmedDurationMs());
            } else if (c.trimStartMs > 0L || (c.sourceDurationMs > 0L && c.trimEndMs < c.sourceDurationMs - 200L)) {
                mb.setClippingConfiguration(
                        new MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(c.trimStartMs)
                                .setEndPositionMs(c.trimEndMs)
                                .build()
                );
            }
            Effects fx = EffectBuilder.buildExportEffects(c, projectAspectRatio);
            EditedMediaItem.Builder eb = new EditedMediaItem.Builder(mb.build())
                    .setEffects(fx)
                    .setRemoveAudio(c.muted || c.isImage);
            if (c.isImage) {
                eb.setFrameRate(30);
                eb.setDurationUs(c.getTrimmedDurationMs() * 1000L);
            }
            items.add(eb.build());
        }

        EditedMediaItemSequence videoSeq = new EditedMediaItemSequence(items);
        Composition.Builder compBuilder = new Composition.Builder(
                bgMusicUri != null
                        ? ImmutableList.of(videoSeq, new EditedMediaItemSequence(
                                ImmutableList.of(new EditedMediaItem.Builder(MediaItem.fromUri(bgMusicUri))
                                        .setRemoveVideo(true)
                                        .build())))
                        : ImmutableList.of(videoSeq)
        );

        DebugTraceUtil.enableTracing = true;
        DebugTraceUtil.reset();

        Transformer transformer = new Transformer.Builder(this)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setMaxDelayBetweenMuxerSamplesMs(120_000L)
                .addListener(new Transformer.Listener() {
                    @Override
                    public void onCompleted(@NonNull Composition composition, @NonNull ExportResult exportResult) {
                        if (!isFinishing() && !isDestroyed() && dialog.isShowing()) {
                            dialog.dismiss();
                        }
                        Uri saved = saveToGallery(outFile);
                        long sizeMbX10 = Math.round((outFile.length() / (1024.0 * 1024.0)) * 10.0);
                        String sizeStr = (sizeMbX10 / 10.0) + " MB";
                        if (!isFinishing() && !isDestroyed()) {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Export Complete")
                                    .setMessage((saved != null
                                            ? "Saved to Movies/ProVideoEditor/" + outFile.getName()
                                            : "Saved to " + outFile.getAbsolutePath())
                                            + "\nSize: " + sizeStr
                                            + "\nDuration: " + TimelineAdapter.formatShort(exportResult.durationMs))
                                    .setPositiveButton("Share", (d, w) -> shareFile(outFile))
                                    .setNegativeButton("Close", null)
                                    .show();
                        }
                    }

                    @Override
                    public void onError(@NonNull Composition composition, @NonNull ExportResult exportResult,
                                        @NonNull ExportException exportException) {
                        if (!isFinishing() && !isDestroyed() && dialog.isShowing()) {
                            dialog.dismiss();
                        }
                        StringBuilder info = new StringBuilder();
                        info.append("Code: ").append(exportException.getErrorCodeName()).append("\n");
                        info.append("Message: ").append(exportException.getMessage()).append("\n");
                        Throwable cause = exportException.getCause();
                        if (cause != null) {
                            info.append("Cause: ").append(cause.getClass().getSimpleName())
                                    .append(": ").append(cause.getMessage()).append("\n");
                        }
                        info.append("Partial file: ").append(outFile.exists() ? outFile.length() + " bytes" : "none");
                        try {
                            String trace = DebugTraceUtil.generateTraceSummary();
                            if (trace != null && !trace.isEmpty()) {
                                String tail = trace.length() > 350 ? trace.substring(trace.length() - 350) : trace;
                                info.append("\nTrace tail: ").append(tail);
                            }
                        } catch (Exception ignored) {}
                        if (!isFinishing() && !isDestroyed()) {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Export Failed")
                                    .setMessage(info.toString())
                                    .setPositiveButton("Close", null)
                                    .show();
                        }
                    }
                })
                .build();
        transformerRef[0] = transformer;

        try {
            transformer.start(compBuilder.build(), outFile.getAbsolutePath());
        } catch (Exception e) {
            if (!isFinishing() && !isDestroyed() && dialog.isShowing()) {
                dialog.dismiss();
            }
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Export Start Failed")
                    .setMessage(e.getClass().getSimpleName() + ": " + e.getMessage())
                    .setPositiveButton("Close", null)
                    .show();
            return;
        }

        ProgressHolder holder = new ProgressHolder();
        Runnable poll = new Runnable() {
            @Override
            public void run() {
                if (!dialog.isShowing()) return;
                int state = transformer.getProgress(holder);
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    pb.setProgress(holder.progress);
                    tvPct.setText("Progress: " + holder.progress + "%");
                } else if (state == Transformer.PROGRESS_STATE_UNAVAILABLE) {
                    tvPct.setText("Finalizing...");
                }
                handler.postDelayed(this, 250L);
            }
        };
        handler.postDelayed(poll, 250L);
    }

    @Nullable
    private Uri saveToGallery(File src) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return Uri.fromFile(src);
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Video.Media.DISPLAY_NAME, src.getName());
            cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ProVideoEditor");
            Uri uri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return null;
            try (FileInputStream in = new FileInputStream(src);
                 OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) return null;
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
            return uri;
        } catch (Exception e) {
            return null;
        }
    }

    private void shareFile(File f) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("video/mp4");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share Video"));
        } catch (Exception e) {
            Toast.makeText(this, "Could not share file", Toast.LENGTH_SHORT).show();
        }
    }

    private interface StringCallback {
        void onPick(String value);
    }

    private interface IntCallback {
        void onValue(int value);
    }

    private View makeChipRow(String[] items, String selected, StringCallback cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (String item : items) {
            boolean isSel = item.equals(selected);
            row.addView(makeButton(item, isSel, v -> cb.onPick(item)));
        }
        return wrapHScroll(row);
    }

    private View makeButton(String text, boolean selected, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(12f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(12), dp(7), dp(12), dp(7));
        tv.setBackgroundResource(selected ? R.drawable.bg_pill_accent : R.drawable.bg_tool_btn);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), dp(4), dp(3), dp(4));
        tv.setLayoutParams(lp);
        tv.setOnClickListener(click);
        return tv;
    }

    private View makeSliderRow(String label, int min, int max, int current, IntCallback cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(2));

        TextView tvLabel = makeLabel(label, 11f, Color.parseColor("#FF9EA4B8"));
        tvLabel.setMinWidth(dp(86));
        row.addView(tvLabel);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(Math.max(0, Math.min(max - min, current - min)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sb.setLayoutParams(lp);

        TextView tvVal = makeLabel(String.valueOf(current), 11f, Color.WHITE);
        tvVal.setMinWidth(dp(34));
        tvVal.setGravity(Gravity.END);

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int v = progress + min;
                tvVal.setText(String.valueOf(v));
                if (fromUser) cb.onValue(v);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        row.addView(sb);
        row.addView(tvVal);
        return row;
    }

    private View wrapHScroll(View inner) {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.addView(inner);
        return hsv;
    }

    private TextView makeLabel(String text, float sp, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        return tv;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null) player.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
