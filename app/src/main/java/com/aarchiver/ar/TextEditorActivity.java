package com.aarchiver.ar;

import android.os.Bundle;
import android.view.MenuItem;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

public class TextEditorActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "file_path";
    private static final long MAX_EDIT_SIZE = 2 * 1024 * 1024; // 2 MB

    private EditText etContent;
    private String filePath;
    private boolean isModified = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_text_editor);

        Toolbar toolbar = findViewById(R.id.toolbar_text_editor);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.text_editor_title);
        }

        etContent = findViewById(R.id.et_text_content);
        FloatingActionButton fabSave = findViewById(R.id.fab_save);

        filePath = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (filePath == null || filePath.isEmpty()) {
            Toast.makeText(this, "No file specified", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        File file = new File(filePath);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setSubtitle(file.getName());
        }

        loadFile(file);

        etContent.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                isModified = true;
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });

        fabSave.setOnClickListener(v -> saveFile());
    }

    private void loadFile(File file) {
        if (!file.exists() || !file.canRead()) {
            Toast.makeText(this, "Cannot read file", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (file.length() > MAX_EDIT_SIZE) {
            Toast.makeText(this, R.string.text_editor_too_large, Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = reader.read(buf)) != -1) {
                sb.append(buf, 0, n);
            }
            etContent.setText(sb.toString());
            isModified = false;
        } catch (IOException e) {
            Toast.makeText(this, "Error reading file: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void saveFile() {
        if (filePath == null) return;
        File file = new File(filePath);
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
            writer.write(etContent.getText().toString());
            isModified = false;
            Toast.makeText(this, R.string.text_editor_saved, Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
            Toast.makeText(this, getString(R.string.text_editor_error) + ": " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onBackPressed() {
        if (isModified) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Unsaved changes")
                    .setMessage("Save changes before leaving?")
                    .setPositiveButton("Save", (d, w) -> {
                        saveFile();
                        finish();
                    })
                    .setNegativeButton("Discard", (d, w) -> finish())
                    .setNeutralButton("Cancel", null)
                    .show();
        } else {
            super.onBackPressed();
        }
    }
}
