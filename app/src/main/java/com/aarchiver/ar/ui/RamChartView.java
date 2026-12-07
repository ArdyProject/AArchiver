package com.aarchiver.ar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayDeque;
import java.util.Deque;

/** Small rolling RAM usage chart, sampled by MainActivity every 500 ms. */
public class RamChartView extends View {
    private final Deque<Integer> samples = new ArrayDeque<>();
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private static final int MAX_SAMPLES = 48;

    public RamChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        linePaint.setColor(Color.rgb(0, 220, 190));
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(3f);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        gridPaint.setColor(Color.argb(55, 255, 255, 255));
        gridPaint.setStrokeWidth(1f);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    }

    public void addSample(int percent) {
        synchronized (samples) {
            samples.addLast(Math.max(0, Math.min(100, percent)));
            while (samples.size() > MAX_SAMPLES) samples.removeFirst();
        }
        postInvalidateOnAnimation();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        canvas.drawLine(0, h * .25f, w, h * .25f, gridPaint);
        canvas.drawLine(0, h * .5f, w, h * .5f, gridPaint);
        canvas.drawLine(0, h * .75f, w, h * .75f, gridPaint);
        Integer[] values;
        synchronized (samples) { values = samples.toArray(new Integer[0]); }
        if (values.length < 1) return;
        path.reset();
        float step = values.length == 1 ? w : w / (MAX_SAMPLES - 1f);
        float startX = w - step * (values.length - 1);
        for (int i = 0; i < values.length; i++) {
            float x = startX + i * step;
            float y = h - (values[i] / 100f) * h;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        canvas.drawPath(path, linePaint);
    }
}
