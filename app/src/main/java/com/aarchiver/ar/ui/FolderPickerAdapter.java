package com.aarchiver.ar.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.aarchiver.ar.R;
import com.aarchiver.ar.fs.FileCopyManager;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Adapter displaying navigable subdirectories inside the Move To destination picker,
 * blocking selection of any folder that is one of the source folders or its descendant.
 */
public class FolderPickerAdapter extends RecyclerView.Adapter<FolderPickerAdapter.PickerViewHolder> {

    public interface OnFolderSelectedListener {
        void onFolderTapped(File folder);
        void onBlockedFolderTapped(File folder);
    }

    private final Context context;
    private final List<File> folders = new ArrayList<>();
    private final List<File> blockedSourceFolders;
    private final OnFolderSelectedListener listener;

    public FolderPickerAdapter(
            Context context,
            List<File> blockedSourceFolders,
            OnFolderSelectedListener listener) {
        this.context = context;
        this.blockedSourceFolders = blockedSourceFolders;
        this.listener = listener;
    }

    public void submitFolders(List<File> newFolders) {
        folders.clear();
        if (newFolders != null) {
            folders.addAll(newFolders);
        }
        notifyDataSetChanged();
    }

    private boolean isBlocked(File folder) {
        if (blockedSourceFolders == null) return false;
        for (File src : blockedSourceFolders) {
            if (src.isDirectory() && FileCopyManager.isSelfOrDescendant(src, folder)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    @Override
    public PickerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_folder_picker, parent, false);
        return new PickerViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull PickerViewHolder holder, int position) {
        File folder = folders.get(position);
        boolean blocked = isBlocked(folder);

        holder.tvName.setText(folder.getName());
        holder.itemView.setAlpha(blocked ? 0.45f : 1.0f);
        holder.ivIcon.setColorFilter(ContextCompat.getColor(
                context, blocked ? R.color.secondary_text : R.color.folder_tint));

        holder.itemView.setOnClickListener(v -> {
            if (listener == null) return;
            if (blocked) {
                listener.onBlockedFolderTapped(folder);
            } else {
                listener.onFolderTapped(folder);
            }
        });
    }

    @Override
    public int getItemCount() {
        return folders.size();
    }

    static class PickerViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivIcon;
        final TextView tvName;

        PickerViewHolder(@NonNull View itemView) {
            super(itemView);
            ivIcon = itemView.findViewById(R.id.iv_picker_folder_icon);
            tvName = itemView.findViewById(R.id.tv_picker_folder_name);
        }
    }
}
