package com.aarchiver.ar;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class FileAdapter extends RecyclerView.Adapter<FileAdapter.FileViewHolder> {

    public interface OnItemInteractionListener {
        void onItemClick(FileItem item);
        void onItemLongClick(FileItem item);
        void onSelectionChanged(int selectedCount, boolean inSelectionMode);
    }

    private final List<FileItem> items = new ArrayList<>();
    private final Set<String> selectedPaths = new HashSet<>();
    private boolean selectionMode = false;
    private final OnItemInteractionListener listener;

    public FileAdapter(OnItemInteractionListener listener) {
        this.listener = listener;
    }

    public void submitList(List<FileItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        if (selectionMode) {
            exitSelectionMode();
        } else {
            notifyDataSetChanged();
        }
    }

    public List<FileItem> getCurrentItems() {
        return new ArrayList<>(items);
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public int getSelectedCount() {
        return selectedPaths.size();
    }

    public void toggleSelection(FileItem item) {
        String path = item.getPath();
        if (selectedPaths.contains(path)) {
            selectedPaths.remove(path);
        } else {
            selectedPaths.add(path);
        }

        if (selectedPaths.isEmpty()) {
            exitSelectionMode();
        } else {
            selectionMode = true;
            notifyDataSetChanged();
            if (listener != null) {
                listener.onSelectionChanged(selectedPaths.size(), true);
            }
        }
    }

    public void selectAll() {
        if (items.isEmpty()) {
            return;
        }
        selectionMode = true;
        if (selectedPaths.size() == items.size()) {
            exitSelectionMode();
            return;
        }
        selectedPaths.clear();
        for (FileItem item : items) {
            selectedPaths.add(item.getPath());
        }
        notifyDataSetChanged();
        if (listener != null) {
            listener.onSelectionChanged(selectedPaths.size(), true);
        }
    }

    public void exitSelectionMode() {
        selectionMode = false;
        selectedPaths.clear();
        notifyDataSetChanged();
        if (listener != null) {
            listener.onSelectionChanged(0, false);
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
        boolean isSelected = selectedPaths.contains(item.getPath());

        holder.tvFileName.setText(item.getName());
        holder.ivFileIcon.setImageResource(resolveIconRes(item));

        String dateText = FileProperties.formatCompactDate(item.getLastModified());
        if (item.isDirectory()) {
            String countLabel = item.getChildCount() == 1 ? "1 item" : item.getChildCount() + " items";
            holder.tvFileMeta.setText(countLabel + "  •  " + dateText);
        } else {
            String sizeLabel = StorageInfo.formatBytes(item.getSize());
            holder.tvFileMeta.setText(sizeLabel + "  •  " + dateText);
        }

        holder.itemView.setSelected(isSelected);
        holder.ivSelectedIndicator.setVisibility(isSelected ? View.VISIBLE : View.GONE);

        holder.itemView.setOnClickListener(v -> {
            if (selectionMode) {
                toggleSelection(item);
            } else if (listener != null) {
                listener.onItemClick(item);
            }
        });

        holder.itemView.setOnLongClickListener(v -> {
            if (!selectionMode) {
                selectionMode = true;
                selectedPaths.add(item.getPath());
                notifyDataSetChanged();
                if (listener != null) {
                    listener.onSelectionChanged(selectedPaths.size(), true);
                }
            } else {
                toggleSelection(item);
            }
            if (listener != null) {
                listener.onItemLongClick(item);
            }
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static int resolveIconRes(FileItem item) {
        if (item.isDirectory()) {
            return R.drawable.ic_folder;
        }
        String ext = item.getExtension();
        switch (ext) {
            case "jpg":
            case "jpeg":
            case "png":
            case "gif":
            case "webp":
            case "bmp":
            case "svg":
                return R.drawable.ic_file_image;
            case "mp4":
            case "mkv":
            case "avi":
            case "mov":
            case "webm":
            case "3gp":
                return R.drawable.ic_file_video;
            case "mp3":
            case "wav":
            case "ogg":
            case "flac":
            case "aac":
            case "m4a":
                return R.drawable.ic_file_audio;
            case "zip":
            case "7z":
            case "rar":
            case "tar":
            case "gz":
            case "bz2":
            case "xz":
                return R.drawable.ic_file_archive;
            case "apk":
            case "apks":
            case "xapk":
                return R.drawable.ic_file_apk;
            case "pdf":
            case "doc":
            case "docx":
            case "txt":
            case "md":
            case "csv":
            case "json":
            case "xml":
            case "html":
            case "java":
            case "kt":
            case "py":
                return R.drawable.ic_file_doc;
            default:
                return R.drawable.ic_file_generic;
        }
    }

    static class FileViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivFileIcon;
        final TextView tvFileName;
        final TextView tvFileMeta;
        final ImageView ivSelectedIndicator;

        FileViewHolder(@NonNull View itemView) {
            super(itemView);
            ivFileIcon = itemView.findViewById(R.id.ivFileIcon);
            tvFileName = itemView.findViewById(R.id.tvFileName);
            tvFileMeta = itemView.findViewById(R.id.tvFileMeta);
            ivSelectedIndicator = itemView.findViewById(R.id.ivSelectedIndicator);
        }
    }
}
