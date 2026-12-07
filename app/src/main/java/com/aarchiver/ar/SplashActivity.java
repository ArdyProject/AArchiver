package com.aarchiver.ar;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class SplashActivity extends AppCompatActivity {

    private ProgressBar progressBar;
    private TextView tvProgress;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int progress = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        progressBar = findViewById(R.id.progress_splash);
        tvProgress = findViewById(R.id.tv_splash_progress);

        // Total ~0.5 seconds (10 steps * 50ms)
        handler.post(new Runnable() {
            @Override
            public void run() {
                progress += 10;
                if (progress > 100) progress = 100;
                progressBar.setProgress(progress);
                tvProgress.setText(progress + "%");

                if (progress < 100) {
                    handler.postDelayed(this, 50);
                } else {
                    handler.post(() -> {
                        startActivity(new Intent(SplashActivity.this, MainActivity.class));
                        finish();
                        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                    });
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
