package com.aarchiver.ar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.ThumbnailUtils;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.aarchiver.ar.R;
import com.aarchiver.ar.fs.FileClipboardManager;
import com.aarchiver.ar.model.FileItem;
import com.aarchiver.ar.util.SelectionManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * High-performance RecyclerView adapter for folders and files with Phase 1 & Phase 2
 * single-tap, long-press multi-selection, and visual distinction for Cut clipboard items.
 */
public class FileAdapter extends RecyclerView.Adapter<FileAdapter.FileViewHolder> {

    public interface OnItemInteractionListener {
        void onItemClick(FileItem item);
        void onItemLongClick(FileItem item);
        void onSelectionChanged(int selectedCount, boolean inSelectionMode);
    }

    private final Context context;
    private final List<FileItem> items = new ArrayList<>();
    private final SelectionManager selectionManager = new SelectionManager();
    private final OnItemInteractionListener listener;
    private final ExecutorService thumbnailExecutor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());

    public FileAdapter(Context context, OnItemInteractionListener listener) {
        this.context = context;
        this.listener = listener;
    }

    public void submitList(List<FileItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        selectionManager.retainValid(items);
        notifySelectionState();
        notifyDataSetChanged();
    }

    public List<FileItem> getCurrentItems() {
        return items;
    }

    public boolean isSelectionMode() {
        return selectionManager.isSelectionMode();
    }

    public int getSelectedCount() {
        return selectionManager.getSelectedCount();
    }

    public List<FileItem> getSelectedItems() {
        return selectionManager.getSelectedItems(items);
    }

    public void enterSelectionWith(FileItem item) {
        selectionManager.enterSelectionWith(item);
        notifyDataSetChanged();
        notifySelectionState();
    }

    public void toggleSelection(FileItem item) {
        selectionManager.toggle(item);
        notifyDataSetChanged();
        notifySelectionState();
    }

    public void selectAll() {
        selectionManager.selectAll(items);
        notifyDataSetChanged();
        notifySelectionState();
    }

    public void clearSelection() {
        selectionManager.deselectAll();
        notifyDataSetChanged();
        notifySelectionState();
    }

    private void notifySelectionState() {
        if (listener != null) {
            listener.onSelectionChanged(
                    selectionManager.getSelectedCount(),
                    selectionManager.isSelectionMode()
            );
        }
    }

    @NonNull
    @Override
    public FileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_file, parent, false);
        return new FileViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FileViewHolder holder, int position) {
        FileItem item = items.get(position);
        boolean isSelected = selectionManager.isSelected(item.getPath());
        boolean isCut = FileClipboardManager.getInstance().isCutItem(item.getPath());

        holder.tvName.setText(item.getName());
        holder.tvDate.setText(dateFormat.format(new Date(item.getLastModified())));

        // Visually distinguish cut items from normal items
        holder.container.setAlpha(isCut ? 0.55f : 1.0f);

        // Reset thumbnail
        holder.ivThumbnail.setVisibility(View.GONE);
        holder.ivThumbnail.setTag(item.getPath());
        holder.ivIcon.setVisibility(View.VISIBLE);
        holder.ivIcon.setPadding(10, 10, 10, 10);

        if (item.isDirectory()) {
            int count = item.getChildCount();
            if (count < 0) {
                holder.tvSize.setText("Folder");
            } else if (count == 1) {
                holder.tvSize.setText("1 item");
            } else {
                holder.tvSize.setText(count + " items");
            }
            holder.ivIcon.setImageResource(R.drawable.ic_folder);
            holder.ivIcon.setColorFilter(ContextCompat.getColor(context, R.color.folder_tint));
        } else {
            holder.tvSize.setText(Formatter.formatShortFileSize(context, item.getSizeBytes()));
            holder.ivIcon.setImageResource(getIconForCategory(item.getCategory()));
            holder.ivIcon.setColorFilter(ContextCompat.getColor(context, R.color.icon_neutral));
            loadThumbnailAsync(holder, item);
        }

        if (isSelected) {
            holder.container.setBackgroundResource(R.drawable.bg_item_selected);
            holder.ivSelectedIndicator.setVisibility(View.VISIBLE);
        } else {
            holder.container.setBackgroundResource(R.drawable.bg_card);
            holder.ivSelectedIndicator.setVisibility(View.GONE);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onItemClick(item);
            }
        });

        holder.itemView.setOnLongClickListener(v -> {
            if (listener != null) {
                listener.onItemLongClick(item);
            }
            return true;
        });
    }

    private void loadThumbnailAsync(FileViewHolder holder, FileItem item) {
        if (item.getCategory() != FileItem.Category.IMAGE
                && item.getCategory() != FileItem.Category.VIDEO) return;
        final String path = item.getPath();
        thumbnailExecutor.execute(() -> {
            Bitmap thumbnail = null;
            try {
                if (item.getCategory() == FileItem.Category.IMAGE) {
                    android.graphics.BitmapFactory.Options opts =
                            new android.graphics.BitmapFactory.Options();
                    opts.inSampleSize = 8;
                    thumbnail = android.graphics.BitmapFactory.decodeFile(path, opts);
                } else {
                    thumbnail = ThumbnailUtils.createVideoThumbnail(
                            path, MediaStore.Video.Thumbnails.MINI_KIND);
                }
            } catch (Exception ignored) {
                // Thumbnail is optional; keep the file icon when decoding fails.
            }
            Bitmap result = thumbnail;
            if (result != null) {
                mainHandler.post(() -> {
                    if (path.equals(holder.ivThumbnail.getTag())) {
                        holder.ivThumbnail.setImageBitmap(result);
                        holder.ivThumbnail.setVisibility(View.VISIBLE);
                        holder.ivIcon.setVisibility(View.GONE);
                    }
                });
            }
        });
    }

    private int getIconForCategory(FileItem.Category category) {
        switch (category) {
            case DOCUMENT:
                return R.drawable.ic_file_doc;
            case IMAGE:
                return R.drawable.ic_file_image;
            case AUDIO:
                return R.drawable.ic_file_audio;
            case VIDEO:
                return R.drawable.ic_file_video;
            case ARCHIVE:
                return R.drawable.ic_file_archive;
            case APK:
                return R.drawable.ic_file_apk;
            case GENERIC:
            default:
                return R.drawable.ic_file_generic;
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class FileViewHolder extends RecyclerView.ViewHolder {
        final LinearLayout container;
        final ImageView ivIcon;
        final ImageView ivThumbnail;
        final TextView tvName;
        final TextView tvSize;
        final TextView tvDate;
        final ImageView ivSelectedIndicator;

        FileViewHolder(@NonNull View itemView) {
            super(itemView);
            container = itemView.findViewById(R.id.container_file_item);
            ivIcon = itemView.findViewById(R.id.iv_file_icon);
            ivThumbnail = itemView.findViewById(R.id.iv_thumbnail);
            tvName = itemView.findViewById(R.id.tv_file_name);
            tvSize = itemView.findViewById(R.id.tv_file_size);
            tvDate = itemView.findViewById(R.id.tv_file_date);
            ivSelectedIndicator = itemView.findViewById(R.id.iv_selected_indicator);
        }
    }
}
