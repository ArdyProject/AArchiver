package com.aarchiver.ar.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.aarchiver.ar.R;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * RecyclerView adapter displaying subdirectories inside the Move To folder selector dialog.
 */
public class MoveFolderAdapter extends RecyclerView.Adapter<MoveFolderAdapter.FolderViewHolder> {

    public interface OnFolderClickListener {
        void onFolderClicked(File folder);
    }

    private final List<File> folders = new ArrayList<>();
    private final OnFolderClickListener listener;

    public MoveFolderAdapter(OnFolderClickListener listener) {
        this.listener = listener;
    }

    public void submitFolders(List<File> newFolders) {
        folders.clear();
        if (newFolders != null) {
            folders.addAll(newFolders);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public FolderViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_move_folder, parent, false);
        return new FolderViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FolderViewHolder holder, int position) {
        File folder = folders.get(position);
        holder.tvName.setText(folder.getName());
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onFolderClicked(folder);
            }
        });
    }

    @Override
    public int getItemCount() {
        return folders.size();
    }

    static class FolderViewHolder extends RecyclerView.ViewHolder {
        final TextView tvName;

        FolderViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tv_move_folder_name);
        }
    }
}
