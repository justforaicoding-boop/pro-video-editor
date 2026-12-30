package com.mendl.provideoeditor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.InputStream;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TimelineAdapter extends RecyclerView.Adapter<TimelineAdapter.ClipVH> {

    public interface OnClipSelectListener {
        void onClipSelected(int position);
    }

    private final List<ClipItem> clips = new ArrayList<>();
    private final Map<String, Bitmap> thumbCache = new HashMap<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final OnClipSelectListener listener;
    private int selectedIndex = 0;

    public TimelineAdapter(OnClipSelectListener listener) {
        this.listener = listener;
    }

    public void submitData(List<ClipItem> items, int selectedIndex) {
        clips.clear();
        clips.addAll(items);
        this.selectedIndex = selectedIndex;
        notifyDataSetChanged();
    }

    public void setSelectedIndex(int idx) {
        this.selectedIndex = idx;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ClipVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_timeline_clip, parent, false);
        return new ClipVH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ClipVH holder, int position) {
        ClipItem item = clips.get(position);
        boolean isSelected = position == selectedIndex;
        holder.clipRoot.setBackgroundResource(
                isSelected ? R.drawable.bg_clip_selected : R.drawable.bg_clip_normal);

        holder.tvLabel.setText("#" + (position + 1));
        holder.tvDuration.setText(formatShort(item.getOutputDurationMs()));

        StringBuilder badges = new StringBuilder();
        if (item.isImage) badges.append("IMG ");
        if (item.chromaEnabled) badges.append("GS ");
        if (Math.abs(item.speed - 1f) > 0.05f) {
            badges.append(String.format(Locale.US, "%.1fx ", item.speed));
        }
        if ((item.filterName != null && !"Original".equals(item.filterName)) || (item.fxName != null && !"None".equals(item.fxName))) {
            badges.append("FX ");
        }
        if (item.motionName != null && !"None".equals(item.motionName)) badges.append("MOV ");
        if (item.fadeInSec > 0.02f || item.fadeOutSec > 0.02f) badges.append("FADE ");
        if (item.muted && !item.isImage) badges.append("🔇");
        String b = badges.toString().trim();
        if (b.isEmpty()) {
            holder.tvBadges.setVisibility(View.GONE);
        } else {
            holder.tvBadges.setVisibility(View.VISIBLE);
            holder.tvBadges.setText(b);
        }

        String cacheKey = item.uri.toString() + "_" + (item.trimStartMs / 1000L);
        Bitmap cached = thumbCache.get(cacheKey);
        if (cached != null) {
            holder.ivThumb.setImageBitmap(cached);
        } else {
            holder.ivThumb.setImageBitmap(null);
            loadThumbAsync(holder.ivThumb.getContext(), item.uri, item.isImage, item.trimStartMs, cacheKey, holder.ivThumb);
        }

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onClipSelected(pos);
            }
        });
    }

    private void loadThumbAsync(Context ctx, Uri uri, boolean isImage, long timeMs, String key, ImageView target) {
        target.setTag(key);
        executor.execute(() -> {
            Bitmap bmp = null;
            if (isImage) {
                try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
                    if (is != null) {
                        Bitmap raw = BitmapFactory.decodeStream(is);
                        if (raw != null) {
                            bmp = Bitmap.createScaledBitmap(raw, 224, 152, true);
                            if (bmp != raw) raw.recycle();
                        }
                    }
                } catch (Exception ignored) {}
            } else {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    mmr.setDataSource(ctx, uri);
                    bmp = mmr.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if (bmp != null) {
                        bmp = Bitmap.createScaledBitmap(bmp, 224, 152, true);
                    }
                } catch (Exception ignored) {
                } finally {
                    try {
                        mmr.release();
                    } catch (Exception ignored) {}
                }
            }
            if (bmp != null) {
                Bitmap finalBmp = bmp;
                thumbCache.put(key, finalBmp);
                mainHandler.post(() -> {
                    if (key.equals(target.getTag())) {
                        target.setImageBitmap(finalBmp);
                    }
                });
            }
        });
    }

    @Override
    public int getItemCount() {
        return clips.size();
    }

    public static String formatShort(long ms) {
        long totalSec = Math.max(0, ms) / 1000L;
        long min = totalSec / 60L;
        long sec = totalSec % 60L;
        long tenths = (Math.max(0, ms) % 1000L) / 100L;
        return String.format(Locale.US, "%02d:%02d.%d", min, sec, tenths);
    }

    static class ClipVH extends RecyclerView.ViewHolder {
        FrameLayout clipRoot;
        ImageView ivThumb;
        TextView tvLabel, tvDuration, tvBadges;

        ClipVH(@NonNull View itemView) {
            super(itemView);
            clipRoot = itemView.findViewById(R.id.clipRoot);
            ivThumb = itemView.findViewById(R.id.ivThumb);
            tvLabel = itemView.findViewById(R.id.tvClipLabel);
            tvDuration = itemView.findViewById(R.id.tvClipDuration);
            tvBadges = itemView.findViewById(R.id.tvClipBadges);
        }
    }
}
