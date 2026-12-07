package com.aarchiver.ar.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.aarchiver.ar.R;
import com.aarchiver.ar.fs.FileNavigation.BreadcrumbSegment;

import java.util.ArrayList;
import java.util.List;

/**
 * Horizontal clickable breadcrumb trail for direct directory jumping.
 */
public class BreadcrumbAdapter extends RecyclerView.Adapter<BreadcrumbAdapter.BreadcrumbViewHolder> {

    public interface OnBreadcrumbClickListener {
        void onBreadcrumbClick(BreadcrumbSegment segment);
    }

    private final Context context;
    private final List<BreadcrumbSegment> segments = new ArrayList<>();
    private final OnBreadcrumbClickListener listener;

    public BreadcrumbAdapter(Context context, OnBreadcrumbClickListener listener) {
        this.context = context;
        this.listener = listener;
    }

    public void submitSegments(List<BreadcrumbSegment> newSegments) {
        segments.clear();
        if (newSegments != null) {
            segments.addAll(newSegments);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public BreadcrumbViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_breadcrumb, parent, false);
        return new BreadcrumbViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BreadcrumbViewHolder holder, int position) {
        BreadcrumbSegment segment = segments.get(position);
        boolean isLast = (position == segments.size() - 1);

        holder.tvName.setText(segment.title);
        if (isLast) {
            holder.tvName.setTextColor(ContextCompat.getColor(context, R.color.primary_text));
            holder.tvName.setTypeface(null, Typeface.BOLD);
            holder.ivSeparator.setVisibility(View.GONE);
        } else {
            holder.tvName.setTextColor(ContextCompat.getColor(context, R.color.secondary_text));
            holder.tvName.setTypeface(null, Typeface.NORMAL);
            holder.ivSeparator.setVisibility(View.VISIBLE);
        }

        holder.tvName.setOnClickListener(v -> {
            if (listener != null) {
                listener.onBreadcrumbClick(segment);
            }
        });
    }

    @Override
    public int getItemCount() {
        return segments.size();
    }

    static class BreadcrumbViewHolder extends RecyclerView.ViewHolder {
        final TextView tvName;
        final ImageView ivSeparator;

        BreadcrumbViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tv_segment_name);
            ivSeparator = itemView.findViewById(R.id.iv_segment_separator);
        }
    }
}
