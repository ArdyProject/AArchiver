package com.aarchiver.ar;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import java.io.File;

public class ImageViewerActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "file_path";
    private static final float MIN_SCALE = 0.5f;
    private static final float MAX_SCALE = 6.0f;

    private ImageView imageView;
    private ScaleGestureDetector scaleDetector;
    private final Matrix matrix = new Matrix();
    private float currentScale = 1.0f;
    private float lastX;
    private float lastY;
    private boolean isDragging;
    private float bitmapWidth;
    private float bitmapHeight;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_image_viewer);

        Toolbar toolbar = findViewById(R.id.toolbar_image_viewer);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("AArchiver Image");
        }

        imageView = findViewById(R.id.iv_full_image);
        imageView.setScaleType(ImageView.ScaleType.MATRIX);

        String path = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (path == null) {
            Toast.makeText(this, "No image specified", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        File file = new File(path);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setSubtitle(file.getName());
        }

        loadImage(path);

        scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector detector) {
                        isDragging = false;
                        return true;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        float requestedScale = currentScale * detector.getScaleFactor();
                        float targetScale = Math.max(MIN_SCALE,
                                Math.min(MAX_SCALE, requestedScale));
                        float actualFactor = targetScale / currentScale;
                        if (Math.abs(actualFactor - 1.0f) > 0.0001f) {
                            matrix.postScale(actualFactor, actualFactor,
                                    detector.getFocusX(), detector.getFocusY());
                            currentScale = targetScale;
                            constrainMatrix();
                            imageView.setImageMatrix(matrix);
                        }
                        return true;
                    }
                });

        imageView.setOnTouchListener((v, event) -> {
            scaleDetector.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = event.getX();
                    lastY = event.getY();
                    isDragging = true;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    isDragging = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (event.getPointerCount() == 1 && !scaleDetector.isInProgress()) {
                        float x = event.getX();
                        float y = event.getY();
                        if (!isDragging) {
                            lastX = x;
                            lastY = y;
                            isDragging = true;
                        } else {
                            matrix.postTranslate(x - lastX, y - lastY);
                            constrainMatrix();
                            imageView.setImageMatrix(matrix);
                            lastX = x;
                            lastY = y;
                        }
                    }
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                    isDragging = false;
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isDragging = false;
                    break;
            }
            return true;
        });
    }

    private void loadImage(String path) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);

            int maxDim = 2048;
            int sample = 1;
            while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
                sample *= 2;
            }

            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeFile(path, opts);
            if (bmp != null) {
                bitmapWidth = bmp.getWidth();
                bitmapHeight = bmp.getHeight();
                imageView.setImageBitmap(bmp);
                imageView.post(this::fitImageToView);
            } else {
                Toast.makeText(this, "Cannot decode image", Toast.LENGTH_SHORT).show();
                finish();
            }
        } catch (OutOfMemoryError | Exception e) {
            Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void fitImageToView() {
        float viewWidth = imageView.getWidth();
        float viewHeight = imageView.getHeight();
        if (viewWidth <= 0 || viewHeight <= 0 || bitmapWidth <= 0 || bitmapHeight <= 0) {
            return;
        }

        currentScale = Math.min(viewWidth / bitmapWidth, viewHeight / bitmapHeight);
        matrix.reset();
        matrix.setScale(currentScale, currentScale);
        float dx = (viewWidth - bitmapWidth * currentScale) / 2.0f;
        float dy = (viewHeight - bitmapHeight * currentScale) / 2.0f;
        matrix.postTranslate(dx, dy);
        imageView.setImageMatrix(matrix);
    }

    private void constrainMatrix() {
        if (bitmapWidth <= 0 || bitmapHeight <= 0 || imageView.getWidth() <= 0) return;

        RectF imageRect = new RectF(0, 0, bitmapWidth, bitmapHeight);
        matrix.mapRect(imageRect);
        float viewWidth = imageView.getWidth();
        float viewHeight = imageView.getHeight();
        float dx = 0;
        float dy = 0;

        if (imageRect.width() <= viewWidth) {
            dx = (viewWidth - imageRect.width()) / 2.0f - imageRect.left;
        } else if (imageRect.left > 0) {
            dx = -imageRect.left;
        } else if (imageRect.right < viewWidth) {
            dx = viewWidth - imageRect.right;
        }

        if (imageRect.height() <= viewHeight) {
            dy = (viewHeight - imageRect.height()) / 2.0f - imageRect.top;
        } else if (imageRect.top > 0) {
            dy = -imageRect.top;
        } else if (imageRect.bottom < viewHeight) {
            dy = viewHeight - imageRect.bottom;
        }

        if (dx != 0 || dy != 0) {
            matrix.postTranslate(dx, dy);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
