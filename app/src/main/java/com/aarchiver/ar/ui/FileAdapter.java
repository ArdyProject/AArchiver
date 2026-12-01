package com.aarchiver.ar.ui;

import android.content.Context;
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
import com.aarchiver.ar.fs.SelectionManager;
import com.aarchiver.ar.model.FileItem;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * High-performance RecyclerView adapter for folders and files with Phase 2
 * SelectionManager integration and visual cut-item state feedback.
 */
public class FileAdapter extends RecyclerView.Adapter<FileAdapter.FileViewHolder> {

    public interface OnItemInteractionListener {
        void onItemClick(FileItem item);
        void onItemLongClick(FileItem item);
    }

    private final Context context;
    private final List<FileItem> items = new ArrayList<>();
    private final SelectionManager selectionManager;
    private final OnItemInteractionListener listener;
    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());

    public FileAdapter(
            Context context,
            SelectionManager selectionManager,
            OnItemInteractionListener listener) {
        this.context = context;
        this.selectionManager = selectionManager;
        this.listener = listener;
    }

    public void submitList(List<FileItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        selectionManager.reconcileWithItems(items);
        notifyDataSetChanged();
    }

    public List<FileItem> getCurrentItems() {
        return items;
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
        boolean isCut = FileClipboardManager.getInstance().isCutPath(item.getPath());

        holder.tvName.setText(item.getName());
        holder.tvDate.setText(dateFormat.format(new Date(item.getLastModified())));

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
        }

        // Visual dimming for items currently queued in Cut clipboard
        holder.container.setAlpha(isCut ? 0.55f : 1.0f);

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
        final TextView tvName;
        final TextView tvSize;
        final TextView tvDate;
        final ImageView ivSelectedIndicator;

        FileViewHolder(@NonNull View itemView) {
            super(itemView);
            container = itemView.findViewById(R.id.container_file_item);
            ivIcon = itemView.findViewById(R.id.iv_file_icon);
            tvName = itemView.findViewById(R.id.tv_file_name);
            tvSize = itemView.findViewById(R.id.tv_file_size);
            tvDate = itemView.findViewById(R.id.tv_file_date);
            ivSelectedIndicator = itemView.findViewById(R.id.iv_selected_indicator);
        }
    }
}
