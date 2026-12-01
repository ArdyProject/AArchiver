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
import com.aarchiver.ar.archive.ArchiveEntryItem;
import com.aarchiver.ar.model.FileItem;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * RecyclerView adapter for browsing archive entries with incremental pagination
 * (preventing UI jank on archives with thousands of entries) and persistent multi-selection.
 */
public class ArchiveEntryAdapter extends RecyclerView.Adapter<ArchiveEntryAdapter.EntryViewHolder> {

    public interface OnEntryInteractionListener {
        void onEntryClick(ArchiveEntryItem entry);
        void onEntryLongClick(ArchiveEntryItem entry);
        void onSelectionChanged(int selectedCount, boolean inSelectionMode);
    }

    private static final int PAGE_SIZE = 250;

    private final Context context;
    private final OnEntryInteractionListener listener;
    private final List<ArchiveEntryItem> fullSourceList = new ArrayList<>();
    private final List<ArchiveEntryItem> visibleItems = new ArrayList<>();
    private final Map<String, ArchiveEntryItem> selectedEntries = new LinkedHashMap<>();
    private boolean selectionMode = false;
    private boolean searchMode = false;
    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());

    public ArchiveEntryAdapter(Context context, OnEntryInteractionListener listener) {
        this.context = context;
        this.listener = listener;
    }

    public void submitEntries(List<ArchiveEntryItem> entries, boolean isSearchMode) {
        this.searchMode = isSearchMode;
        fullSourceList.clear();
        visibleItems.clear();
        if (entries != null && !entries.isEmpty()) {
            fullSourceList.addAll(entries);
            int initialCount = Math.min(PAGE_SIZE, fullSourceList.size());
            visibleItems.addAll(fullSourceList.subList(0, initialCount));
        }
        notifyDataSetChanged();
    }

    public boolean hasMoreToLoad() {
        return visibleItems.size() < fullSourceList.size();
    }

    public void loadNextPage() {
        int currentSize = visibleItems.size();
        if (currentSize >= fullSourceList.size()) return;
        int nextEnd = Math.min(currentSize + PAGE_SIZE, fullSourceList.size());
        visibleItems.addAll(fullSourceList.subList(currentSize, nextEnd));
        notifyItemRangeInserted(currentSize, nextEnd - currentSize);
    }

    public List<ArchiveEntryItem> getCurrentSourceItems() {
        return new ArrayList<>(fullSourceList);
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public int getSelectedCount() {
        return selectedEntries.size();
    }

    public List<ArchiveEntryItem> getSelectedEntries() {
        return new ArrayList<>(selectedEntries.values());
    }

    public void enterSelectionWith(ArchiveEntryItem entry) {
        if (entry == null) return;
        selectionMode = true;
        selectedEntries.put(entry.getInternalPath(), entry);
        notifyDataSetChanged();
        notifySelectionChanged();
    }

    public void toggleSelection(ArchiveEntryItem entry) {
        if (entry == null) return;
        String key = entry.getInternalPath();
        if (selectedEntries.containsKey(key)) {
            selectedEntries.remove(key);
        } else {
            selectedEntries.put(key, entry);
        }
        if (selectedEntries.isEmpty()) {
            selectionMode = false;
        }
        notifyDataSetChanged();
        notifySelectionChanged();
    }

    public void selectAllCurrent() {
        if (fullSourceList.isEmpty()) return;
        selectionMode = true;
        for (ArchiveEntryItem item : fullSourceList) {
            selectedEntries.put(item.getInternalPath(), item);
        }
        notifyDataSetChanged();
        notifySelectionChanged();
    }

    public void clearSelection() {
        selectedEntries.clear();
        selectionMode = false;
        notifyDataSetChanged();
        notifySelectionChanged();
    }

    private void notifySelectionChanged() {
        if (listener != null) {
            listener.onSelectionChanged(selectedEntries.size(), selectionMode);
        }
    }

    @NonNull
    @Override
    public EntryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_archive_entry, parent, false);
        return new EntryViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull EntryViewHolder holder, int position) {
        ArchiveEntryItem item = visibleItems.get(position);
        boolean isSelected = selectedEntries.containsKey(item.getInternalPath());

        holder.tvName.setText(item.getName());
        holder.ivLock.setVisibility(item.isEncrypted() ? View.VISIBLE : View.GONE);

        if (!item.isDirectory() && !item.getExtension().isEmpty()) {
            holder.tvExt.setText(item.getExtension().toUpperCase(Locale.ROOT));
            holder.tvExt.setVisibility(View.VISIBLE);
        } else {
            holder.tvExt.setVisibility(View.GONE);
        }

        if (searchMode) {
            holder.tvPathSub.setText(item.getInternalPath());
            holder.tvPathSub.setVisibility(View.VISIBLE);
        } else {
            holder.tvPathSub.setVisibility(View.GONE);
        }

        if (item.isDirectory()) {
            holder.ivIcon.setImageResource(R.drawable.ic_folder);
            holder.ivIcon.setColorFilter(ContextCompat.getColor(context, R.color.folder_tint));
        } else {
            holder.ivIcon.setImageResource(getIconForCategory(item.getCategory()));
            holder.ivIcon.setColorFilter(ContextCompat.getColor(context, R.color.icon_neutral));
        }

        holder.tvMeta.setText(buildMetaLine(item));

        if (isSelected) {
            holder.container.setBackgroundResource(R.drawable.bg_item_selected);
            holder.ivSelected.setVisibility(View.VISIBLE);
        } else {
            holder.container.setBackgroundResource(R.drawable.bg_card);
            holder.ivSelected.setVisibility(View.GONE);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onEntryClick(item);
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (listener != null) listener.onEntryLongClick(item);
            return true;
        });
    }

    private String buildMetaLine(ArchiveEntryItem item) {
        StringBuilder sb = new StringBuilder();
        if (item.isDirectory()) {
            sb.append(item.isSyntheticDirectory() ? "Folder" : "Folder");
        } else {
            if (item.getUncompressedSize() >= 0) {
                sb.append(Formatter.formatShortFileSize(context, item.getUncompressedSize()));
            } else {
                sb.append("Size unknown");
            }
            if (item.getCompressedSize() >= 0) {
                sb.append(" (")
                        .append(Formatter.formatShortFileSize(context, item.getCompressedSize()))
                        .append(" packed)");
            }
        }
        if (item.getLastModifiedMillis() > 0) {
            sb.append(" • ").append(dateFormat.format(new Date(item.getLastModifiedMillis())));
        }
        if (item.isSymlink()) {
            sb.append(" • Symlink (blocked)");
        } else if (item.isUnsafePath()) {
            sb.append(" • Unsafe path");
        }
        return sb.toString();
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
        return visibleItems.size();
    }

    static class EntryViewHolder extends RecyclerView.ViewHolder {
        final LinearLayout container;
        final ImageView ivIcon;
        final TextView tvName;
        final ImageView ivLock;
        final TextView tvExt;
        final TextView tvPathSub;
        final TextView tvMeta;
        final ImageView ivSelected;

        EntryViewHolder(@NonNull View itemView) {
            super(itemView);
            container = itemView.findViewById(R.id.container_archive_entry);
            ivIcon = itemView.findViewById(R.id.iv_entry_icon);
            tvName = itemView.findViewById(R.id.tv_entry_name);
            ivLock = itemView.findViewById(R.id.iv_entry_lock);
            tvExt = itemView.findViewById(R.id.tv_entry_ext);
            tvPathSub = itemView.findViewById(R.id.tv_entry_path_sub);
            tvMeta = itemView.findViewById(R.id.tv_entry_meta);
            ivSelected = itemView.findViewById(R.id.iv_entry_selected);
        }
    }
}
