package com.aarchiver.ar;

import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;

public class AudioPlayerActivity extends AppCompatActivity {
    private MediaPlayer player;
    private SeekBar seekBar;
    private Button playButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable updater = new Runnable() { public void run() {
        if (player != null && player.isPlaying()) { seekBar.setProgress(player.getCurrentPosition()); handler.postDelayed(this, 250); }
    }};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String path = getIntent().getStringExtra("path");
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(24,24,24,24);
        TextView title = new TextView(this); title.setText(getIntent().getStringExtra("name")); root.addView(title);
        seekBar = new SeekBar(this); root.addView(seekBar);
        LinearLayout controls = new LinearLayout(this);
        playButton = new Button(this); playButton.setText(R.string.audio_play);
        Button stop = new Button(this); stop.setText("Stop"); controls.addView(playButton); controls.addView(stop); root.addView(controls); setContentView(root);
        try { player = new MediaPlayer(); player.setDataSource(path); player.prepare(); seekBar.setMax(player.getDuration());
            playButton.setOnClickListener(v -> toggle()); stop.setOnClickListener(v -> { player.pause(); player.seekTo(0); playButton.setText(R.string.audio_play); seekBar.setProgress(0); });
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar b,int p,boolean f){ if(f&&player!=null)player.seekTo(p); } public void onStartTrackingTouch(SeekBar b){} public void onStopTrackingTouch(SeekBar b){} });
        } catch (IOException e) { finish(); }
    }
    private void toggle() { if (player.isPlaying()) { player.pause(); playButton.setText(R.string.audio_play); } else { player.start(); playButton.setText(R.string.audio_pause); handler.post(updater); } }
    @Override protected void onDestroy() { handler.removeCallbacksAndMessages(null); if(player!=null){player.release();player=null;} super.onDestroy(); }
}
