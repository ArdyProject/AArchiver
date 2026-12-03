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
import com.aarchiver.ar.archive.ArchiveEntryInfo;
import com.aarchiver.ar.archive.ArchiveIndex;
import com.aarchiver.ar.archive.ArchiveSelection;
import com.aarchiver.ar.model.FileItem;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Rows for the entries of one archive folder, or for search results. Only the entries that are on screen are
 * bound, so folders with tens of thousands of entries stay smooth. The list holds references to the
 * index's entries and never copies file contents.
 */
public class ArchiveEntryAdapter extends RecyclerView.Adapter<ArchiveEntryAdapter.EntryViewHolder> {

    public interface Listener {
        void onEntryClick(ArchiveEntryInfo entry, int position);

        void onEntryLongClick(ArchiveEntryInfo entry, int position);
    }

    private final Context context;
    private final ArchiveSelection selection;
    private final Listener listener;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());

    private List<ArchiveEntryInfo> entries = Collections.emptyList();
    private ArchiveIndex index;
    private boolean showPath;

    public ArchiveEntryAdapter(Context context, ArchiveSelection selection, Listener listener) {
        this.context = context;
        this.selection = selection;
        this.listener = listener;
    }

    /** @param showPath true for search results, which show the full path inside the archive */
    public void submit(List<ArchiveEntryInfo> newEntries, ArchiveIndex archiveIndex, boolean showPath) {
        this.entries = newEntries == null ? Collections.<ArchiveEntryInfo>emptyList() : newEntries;
        this.index = archiveIndex;
        this.showPath = showPath;
        notifyDataSetChanged();
    }

    public List<ArchiveEntryInfo> getEntries() {
        return new ArrayList<>(entries);
    }

    public int positionOf(String path) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).path.equals(path)) return i;
        }
        return -1;
    }

    @NonNull
    @Override
    public EntryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_archive_entry, parent, false);
        return new EntryViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull final EntryViewHolder holder, int position) {
        final ArchiveEntryInfo entry = entries.get(position);

        holder.tvName.setText(entry.name());
        holder.tvMeta.setText(buildMeta(entry));
        if (showPath) {
            holder.tvPath.setVisibility(View.VISIBLE);
            holder.tvPath.setText("/" + entry.path);
        } else {
            holder.tvPath.setVisibility(View.GONE);
        }

        if (entry.isDirectory()) {
            holder.ivIcon.setImageResource(R.drawable.ic_folder);
            holder.ivIcon.setColorFilter(ContextCompat.getColor(context, R.color.folder_tint));
        } else {
            holder.ivIcon.setImageResource(iconFor(entry));
            holder.ivIcon.setColorFilter(ContextCompat.getColor(context, R.color.icon_neutral));
        }

        holder.ivLock.setVisibility(entry.isEncrypted() && !entry.isDirectory() ? View.VISIBLE : View.GONE);

        boolean selected = selection.contains(entry.path);
        holder.ivSelected.setVisibility(selected ? View.VISIBLE : View.GONE);
        holder.container.setBackgroundResource(selected ? R.drawable.bg_item_selected : R.drawable.bg_card);

        holder.container.setOnClickListener(v -> {
            int adapterPosition = holder.getAdapterPosition();
            if (adapterPosition != RecyclerView.NO_POSITION) listener.onEntryClick(entries.get(adapterPosition), adapterPosition);
        });
        holder.container.setOnLongClickListener(v -> {
            int adapterPosition = holder.getAdapterPosition();
            if (adapterPosition != RecyclerView.NO_POSITION) listener.onEntryLongClick(entries.get(adapterPosition), adapterPosition);
            return true;
        });
    }

    private String buildMeta(ArchiveEntryInfo entry) {
        StringBuilder meta = new StringBuilder();
        if (entry.isDirectory()) {
            int children = index == null ? 0 : index.childCount(entry.path);
            if (children == 0) meta.append(context.getString(R.string.archive_folder_empty_item));
            else if (children == 1) meta.append(context.getString(R.string.archive_folder_one_item));
            else meta.append(context.getString(R.string.archive_folder_items, children));
        } else {
            if (entry.size() >= 0) meta.append(Formatter.formatFileSize(context, entry.size()));
            if (entry.compressedSize() >= 0 && entry.size() > 0) {
                append(meta, context.getString(R.string.archive_entry_packed,
                        Formatter.formatFileSize(context, entry.compressedSize())));
            }
        }
        if (entry.modifiedMillis() > 0) append(meta, dateFormat.format(new Date(entry.modifiedMillis())));
        return meta.toString();
    }

    private static void append(StringBuilder builder, String part) {
        if (builder.length() > 0) builder.append(" • ");
        builder.append(part);
    }

    /** Icon for an entry: a folder, or a file icon chosen from the extension. */
    public static int iconFor(ArchiveEntryInfo entry) {
        if (entry.isDirectory()) return R.drawable.ic_folder;
        return iconFor(FileItem.categoryForExtension(entry.extension()));
    }

    private static int iconFor(FileItem.Category category) {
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
            default:
                return R.drawable.ic_file_generic;
        }
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    static class EntryViewHolder extends RecyclerView.ViewHolder {
        final LinearLayout container;
        final ImageView ivIcon;
        final TextView tvName;
        final TextView tvMeta;
        final TextView tvPath;
        final ImageView ivLock;
        final ImageView ivSelected;

        EntryViewHolder(@NonNull View itemView) {
            super(itemView);
            container = itemView.findViewById(R.id.container_archive_entry);
            ivIcon = itemView.findViewById(R.id.iv_archive_icon);
            tvName = itemView.findViewById(R.id.tv_archive_entry_name);
            tvMeta = itemView.findViewById(R.id.tv_archive_entry_meta);
            tvPath = itemView.findViewById(R.id.tv_archive_entry_path);
            ivLock = itemView.findViewById(R.id.iv_archive_lock);
            ivSelected = itemView.findViewById(R.id.iv_archive_selected);
        }
    }
}
