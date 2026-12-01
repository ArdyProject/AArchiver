package com.aarchiver.ar.archive;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import com.aarchiver.ar.R;
import com.google.android.material.button.MaterialButton;

import java.util.Arrays;

/**
 * Manages archive session passwords purely in memory.
 * Never persists passwords to disk or SharedPreferences and never logs passwords.
 */
public final class ArchivePasswordManager {

    public interface PasswordPromptCallback {
        void onPasswordSubmitted(char[] password);
        void onCancelled();
    }

    private char[] sessionPassword;

    public synchronized boolean hasPassword() {
        return sessionPassword != null && sessionPassword.length > 0;
    }

    public synchronized void setPassword(char[] password) {
        clear();
        if (password != null && password.length > 0) {
            sessionPassword = Arrays.copyOf(password, password.length);
        }
    }

    public synchronized char[] getPasswordCopy() {
        if (sessionPassword == null || sessionPassword.length == 0) {
            return null;
        }
        return Arrays.copyOf(sessionPassword, sessionPassword.length);
    }

    public synchronized void clear() {
        if (sessionPassword != null) {
            Arrays.fill(sessionPassword, '\0');
            sessionPassword = null;
        }
    }

    public static void promptPassword(
            final Activity activity,
            final String archiveName,
            final boolean isRetry,
            final String customMessage,
            final PasswordPromptCallback callback) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            if (callback != null) callback.onCancelled();
            return;
        }

        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) {
                if (callback != null) callback.onCancelled();
                return;
            }

            View view = LayoutInflater.from(activity).inflate(R.layout.dialog_archive_password, null);
            TextView tvTitle = view.findViewById(R.id.tv_pwd_title);
            TextView tvSubtitle = view.findViewById(R.id.tv_pwd_subtitle);
            EditText etPassword = view.findViewById(R.id.et_pwd_input);
            TextView tvToggle = view.findViewById(R.id.tv_pwd_toggle);
            TextView tvError = view.findViewById(R.id.tv_pwd_error);
            MaterialButton btnCancel = view.findViewById(R.id.btn_pwd_cancel);
            MaterialButton btnUnlock = view.findViewById(R.id.btn_pwd_unlock);

            tvTitle.setText(isRetry
                    ? activity.getString(R.string.archive_password_retry_title)
                    : activity.getString(R.string.archive_password_required_title));
            tvSubtitle.setText(customMessage != null && !customMessage.isEmpty()
                    ? customMessage
                    : activity.getString(R.string.archive_password_subtitle, archiveName));

            if (isRetry) {
                tvError.setText(R.string.archive_password_incorrect);
                tvError.setVisibility(View.VISIBLE);
            } else {
                tvError.setVisibility(View.GONE);
            }

            tvToggle.setOnClickListener(v -> {
                boolean hidden = etPassword.getTransformationMethod() instanceof PasswordTransformationMethod;
                etPassword.setTransformationMethod(hidden
                        ? HideReturnsTransformationMethod.getInstance()
                        : PasswordTransformationMethod.getInstance());
                etPassword.setSelection(etPassword.getText().length());
                tvToggle.setText(hidden ? R.string.pwd_hide : R.string.pwd_show);
            });

            AlertDialog dialog = new AlertDialog.Builder(activity)
                    .setView(view)
                    .setCancelable(false)
                    .create();

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            btnCancel.setOnClickListener(v -> {
                etPassword.setText("");
                dialog.dismiss();
                if (callback != null) callback.onCancelled();
            });

            btnUnlock.setOnClickListener(v -> {
                int len = etPassword.getText().length();
                if (len == 0) {
                    tvError.setText(R.string.archive_password_empty);
                    tvError.setVisibility(View.VISIBLE);
                    return;
                }
                char[] entered = new char[len];
                etPassword.getText().getChars(0, len, entered, 0);
                etPassword.setText("");
                dialog.dismiss();
                if (callback != null) callback.onPasswordSubmitted(entered);
            });

            dialog.show();
            etPassword.requestFocus();
        });
    }
}
