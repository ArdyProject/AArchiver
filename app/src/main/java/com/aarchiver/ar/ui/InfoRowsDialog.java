package com.aarchiver.ar.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.aarchiver.ar.R;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A simple read-only dialog of label/value rows (archive and entry properties, extraction reports). */
public final class InfoRowsDialog {

    public static final class Row {
        final String key;
        final String label;
        final String value;

        Row(String key, String label, String value) {
            this.key = key;
            this.label = label;
            this.value = value;
        }
    }

    public static Row row(String label, String value) {
        return new Row(null, label, value);
    }

    /** A row whose value can be replaced later with {@link #update(String, String)}. */
    public static Row row(String key, String label, String value) {
        return new Row(key, label, value);
    }

    /** A row without a label, for plain messages. */
    public static Row message(String text) {
        return new Row(null, "", text);
    }

    private final AlertDialog dialog;
    private final Map<String, TextView> valueViews = new HashMap<>();

    private InfoRowsDialog(AlertDialog dialog) {
        this.dialog = dialog;
    }

    public static InfoRowsDialog show(Activity activity, String title, List<Row> rows) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_info_rows, null);
        ((TextView) view.findViewById(R.id.tv_info_title)).setText(title);
        LinearLayout container = view.findViewById(R.id.layout_info_rows);
        MaterialButton btnClose = view.findViewById(R.id.btn_info_close);

        AlertDialog dialog = new AlertDialog.Builder(activity).setView(view).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        InfoRowsDialog handle = new InfoRowsDialog(dialog);

        List<Row> shown = rows == null ? new ArrayList<Row>() : rows;
        for (Row row : shown) {
            View item = LayoutInflater.from(activity).inflate(R.layout.item_info_row, container, false);
            TextView tvLabel = item.findViewById(R.id.tv_info_label);
            TextView tvValue = item.findViewById(R.id.tv_info_value);
            if (row.label == null || row.label.isEmpty()) tvLabel.setVisibility(View.GONE);
            else tvLabel.setText(row.label);
            tvValue.setText(row.value);
            if (row.key != null) handle.valueViews.put(row.key, tvValue);
            container.addView(item);
        }

        btnClose.setOnClickListener(v -> dialog.dismiss());
        if (!activity.isFinishing() && !activity.isDestroyed()) dialog.show();
        return handle;
    }

    /** Replaces the value of a keyed row; ignored once the dialog is gone. */
    public void update(String key, String value) {
        TextView view = valueViews.get(key);
        if (view != null && dialog.isShowing()) view.setText(value);
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }
}
