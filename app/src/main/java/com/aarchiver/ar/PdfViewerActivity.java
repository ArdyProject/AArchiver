package com.aarchiver.ar;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;

public class PdfViewerActivity extends AppCompatActivity {
    private PdfRenderer renderer;
    private ParcelFileDescriptor descriptor;
    private ImageView pageView;
    private TextView pageLabel;
    private int pageIndex;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String path = getIntent().getStringExtra("path");
        if (path == null) { finish(); return; }
        try {
            descriptor = ParcelFileDescriptor.open(new File(path), ParcelFileDescriptor.MODE_READ_ONLY);
            renderer = new PdfRenderer(descriptor);
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            pageView = new ImageView(this);
            pageView.setBackgroundColor(Color.DKGRAY);
            pageView.setAdjustViewBounds(true);
            root.addView(pageView, new LinearLayout.LayoutParams(-1, 0, 1));
            LinearLayout controls = new LinearLayout(this);
            controls.setGravity(android.view.Gravity.CENTER);
            Button prev = new Button(this); prev.setText(R.string.pdf_previous);
            Button next = new Button(this); next.setText(R.string.pdf_next);
            pageLabel = new TextView(this); pageLabel.setTextColor(Color.WHITE);
            controls.addView(prev); controls.addView(pageLabel); controls.addView(next);
            root.addView(controls, new LinearLayout.LayoutParams(-1, -2));
            root.setBackgroundColor(Color.BLACK); setContentView(root);
            prev.setOnClickListener(v -> showPage(pageIndex - 1));
            next.setOnClickListener(v -> showPage(pageIndex + 1));
            showPage(0);
        } catch (Exception e) { finish(); }
    }

    private void showPage(int index) {
        if (renderer == null || index < 0 || index >= renderer.getPageCount()) return;
        pageIndex = index;
        PdfRenderer.Page page = renderer.openPage(index);
        Bitmap bitmap = Bitmap.createBitmap(page.getWidth() * 2, page.getHeight() * 2, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.WHITE);
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        page.close(); pageView.setImageBitmap(bitmap);
        pageLabel.setText("  " + (index + 1) + " / " + renderer.getPageCount() + "  ");
    }

    @Override protected void onDestroy() {
        if (renderer != null) renderer.close();
        if (descriptor != null) try { descriptor.close(); } catch (Exception ignored) {}
        super.onDestroy();
    }
}
